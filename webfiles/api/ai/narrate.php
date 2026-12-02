<?php
/** POST ai/narrate.php { ...identity, system, prompt, max_tokens } → { success, text }. No scan charged. */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');
@set_time_limit(90);

$mentor = api_mentor();
$student = api_student($mentor);
$system = clean_str(input('system', ''), 4000);
$prompt = clean_str(input('prompt', ''), 12000);
$max = max(64, min(1024, input_int('max_tokens', 550)));
if ($prompt === '') {
    fail('BAD_INPUT', 'Nothing to narrate.', 400);
}
if (!rate_limit_hit('ai_narrate', 's' . $student['id'], (int) AI_NARRATE_DAILY_LIMIT, 86400)) {
    fail('RATE_LIMITED', "You've reached today's AI explanation limit. Try again tomorrow.", 429);
}

$res = gemini_generate($mentor, [
    'system' => $system !== '' ? $system : 'You explain a completed technical analysis to a retail trader. Describe; never recommend.',
    'parts' => [['text' => $prompt]],
    'json' => false,
    'max_tokens' => $max,
    'temperature' => 0.4,
]);
if (!$res['ok']) {
    fail($res['code'], $res['message'], gemini_error_status($res['code']));
}
ok(['text' => trim($res['text'])]);
