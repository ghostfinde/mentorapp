<?php
/**
 * POST scans/analyze.php
 * { mentor_code, device_id, user_id?, image_base64, strategy, symbol, timeframe, source }
 * → { success, balance, model, scan_id, result: {...scanner JSON...} }
 *
 * The scan is deducted only after Gemini returned a valid JSON analysis.
 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');
@set_time_limit(120);

$t0 = microtime(true);
$mentor = api_mentor();
$student = api_student($mentor);

if ((int) $mentor['mod_scanner'] !== 1 && (int) $mentor['mod_bot'] !== 1) {
    fail('MODULE_DISABLED', 'The scanner is switched off for this app.', 403);
}

$strategyKey = preg_replace('/[^a-z0-9_]/', '', strtolower(clean_str(input('strategy', 'price_action'), 40)));
if ($strategyKey === '') {
    $strategyKey = 'price_action';
}
$symbol = strtoupper(preg_replace('/[^A-Za-z0-9._#\/-]/', '', clean_str(input('symbol', 'AUTO'), 30)));
if ($symbol === '') {
    $symbol = 'AUTO';
}
$timeframe = strtoupper(preg_replace('/[^A-Za-z0-9]/', '', clean_str(input('timeframe', 'AUTO'), 6)));
$validTf = ['AUTO', 'M1', 'M5', 'M15', 'M30', 'H1', 'H4', 'D1', 'W1', 'MN1', 'MN'];
if (!in_array($timeframe, $validTf, true)) {
    $timeframe = 'AUTO';
}
$source = in_array(input('source', 'scanner'), ['scanner', 'bot'], true) ? input('source') : 'scanner';

/** Writes the scan log row and returns its id. */
$log = function (bool $success, bool $charged, ?string $model, ?string $code, ?string $msg, array $usage = []) use ($mentor, $student, $strategyKey, $symbol, $timeframe, $source, $t0): int {
    db_exec(
        'INSERT INTO scan_logs (mentor_id, student_id, strategy_key, symbol, timeframe, source, model, success, charged, error_code, error_message,
                                prompt_tokens, output_tokens, total_tokens, duration_ms, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)',
        [
            $mentor['id'], $student['id'], $strategyKey, $symbol, $timeframe, $source, $model, $success ? 1 : 0, $charged ? 1 : 0,
            $code, $msg !== null ? substr($msg, 0, 500) : null, $usage[0] ?? null, $usage[1] ?? null, $usage[2] ?? null,
            (int) round((microtime(true) - $t0) * 1000), now(),
        ]
    );
    return db_insert_id();
};

// 1. Balance
if (student_balance((int) $student['id']) <= 0) {
    $log(false, false, null, 'NO_BALANCE', null);
    fail('NO_BALANCE', 'You have no scans left. Top up in the Scan Store.', 402, ['balance' => 0]);
}

// 2. Image
$img = input('image_base64', '');
if (!is_string($img) || $img === '') {
    fail('BAD_IMAGE', 'No chart image was sent.', 400);
}
if (strpos($img, 'base64,') !== false) {
    $img = substr($img, strpos($img, 'base64,') + 7);
}
$img = preg_replace('/\s+/', '', $img);
$bin = base64_decode($img, true);
if ($bin === false || strlen($bin) < 100) {
    fail('BAD_IMAGE', 'The chart image could not be read. Please try again.', 400);
}
if (strlen($bin) > SCAN_IMAGE_MAX_BYTES) {
    fail('BAD_IMAGE', 'The chart image is too large.', 400);
}
$finfo = new finfo(FILEINFO_MIME_TYPE);
$mime = $finfo->buffer($bin);
if (!in_array($mime, ['image/jpeg', 'image/png', 'image/webp'], true)) {
    fail('BAD_IMAGE', 'The chart must be a JPEG or PNG image.', 400);
}
unset($bin);

// 3. Strategy prompt (mentor override → built-in)
$strategy = mentor_strategy_for_scan((int) $mentor['id'], $strategyKey);
if (!$strategy) {
    $strategy = mentor_strategy_for_scan((int) $mentor['id'], 'price_action');
    if (!$strategy) {
        fail('BAD_STRATEGY', 'That strategy is not available.', 400);
    }
}

// 4. User text, like the original app built it
if ($symbol === 'AUTO') {
    $text = "Analyze this chart using the {$strategy['name']} strategy. Identify the instrument from the chart if possible.";
} else {
    $text = "Symbol: $symbol  (brokers add suffixes like 'm', '.r', '#', 'c', 'pro' — treat the symbol as the standard underlying instrument: "
        . "e.g. XAUUSDm = Gold/XAUUSD, EURUSDm = EUR/USD, BTCUSD# = Bitcoin). Analyze this $symbol chart using the {$strategy['name']} strategy.";
}
if ($timeframe !== 'AUTO') {
    $text .= " Timeframe: $timeframe (report this timeframe in the \"timeframe\" field).";
}
$text .= ' Return raw JSON only. Include a symbol field for the instrument visibly labelled on the chart.';

// 5. Generate the analysis using the server's Gemini configuration
$res = gemini_generate($mentor, [
    'system' => $strategy['prompt'] . "\nInclude a top-level JSON field named symbol. Use the visible ticker without the exchange prefix. "
        . "Use XAUUSD for a chart explicitly labelled Gold and XAGUSD for one labelled Silver. "
        . "Return null when the instrument label is missing, illegible or ambiguous. Do not guess from the price or assume the requested symbol is visible.",
    'parts' => [
        ['inline_data' => ['mime_type' => $mime === 'image/webp' ? 'image/webp' : ($mime === 'image/png' ? 'image/png' : 'image/jpeg'), 'data' => $img]],
        ['text' => $text],
    ],
    'json' => true,
    'max_tokens' => 1024,
    'temperature' => 0.4,
]);
unset($img);

if (!$res['ok']) {
    $log(false, false, $res['model'] ?? null, $res['code'], ($res['message'] ?? '') . (isset($res['detail']) ? ' | ' . $res['detail'] : '') . ' [HTTP ' . ($res['status'] ?? 0) . ']', $res['usage'] ?? []);
    fail($res['code'], $res['message'], gemini_error_status($res['code']));
}

$result = parse_model_json($res['text']);
if ($result === null || !isset($result['trend'])) {
    $log(false, false, $res['model'], 'AI_BAD_JSON', substr($res['text'], 0, 400), $res['usage']);
    fail('AI_BAD_JSON', 'The scanner could not read this chart clearly. Please try again — you were not charged.', 502);
}

// 6. Deduct atomically only now
if (!student_debit_one($student, 'scan')) {
    $log(false, false, $res['model'], 'NO_BALANCE', 'Balance reached 0 during the scan', $res['usage']);
    fail('NO_BALANCE', 'You have no scans left. Top up in the Scan Store.', 402, ['balance' => 0]);
}
$scanId = $log(true, true, $res['model'], null, null, $res['usage']);
db_exec("UPDATE scan_ledger SET ref = ? WHERE student_id = ? AND reason = 'scan' AND ref IS NULL ORDER BY id DESC LIMIT 1", ['scan:' . $scanId, $student['id']]);

// Return the model's strings as-is; only normalise the shape so the app's parser is happy.
$out = [];
foreach (['trend', 'confidence', 'patterns', 'support', 'resistance', 'bias', 'timeframe', 'entry', 'stop_loss', 'take_profit', 'rr_ratio', 'strategy'] as $k) {
    $out[$k] = $result[$k] ?? null;
}
$detected = $result['symbol'] ?? null;
$out['symbol'] = is_string($detected) && preg_match('~\A[A-Za-z0-9][A-Za-z0-9._#/\-]{1,29}\z~', trim($detected))
    ? trim($detected)
    : null;
$out['trend'] = strtoupper((string) $out['trend']);
$out['confidence'] = is_numeric($out['confidence']) ? (int) $out['confidence'] : 50;
if (!is_array($out['patterns'])) {
    $out['patterns'] = $out['patterns'] ? [(string) $out['patterns']] : [];
}
foreach (['support', 'resistance', 'entry', 'stop_loss', 'take_profit', 'rr_ratio', 'bias', 'timeframe', 'strategy'] as $k) {
    if ($out[$k] !== null && !is_string($out[$k])) {
        $out[$k] = is_scalar($out[$k]) ? (string) $out[$k] : json_encode($out[$k]);
    }
}
if ($out['bias'] === null) {
    $out['bias'] = 'No clear bias detected.';
}
if ($out['timeframe'] === null) {
    $out['timeframe'] = $timeframe !== 'AUTO' ? $timeframe : 'Unknown';
}

ok([
    'balance' => student_balance((int) $student['id']),
    'model' => $res['model'],
    'scan_id' => $scanId,
    'result' => $out,
]);
