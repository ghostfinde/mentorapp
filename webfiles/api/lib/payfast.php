<?php
/**
 * PayFast helpers: merchant selection, signatures, ITN validation.
 *
 * Today every mentor is paid through the platform's SANDBOX merchant (PAYFAST_SANDBOX = true).
 * To go live later: set PAYFAST_SANDBOX = false with the platform's live merchant details, and/or set
 * PAYFAST_ALLOW_MENTOR_ACCOUNTS = true and fill a mentor's payfast_* columns with payfast_live = 1.
 */

/** The platform's own merchant account (used for everything mentors buy from MentorApp). */
function payfast_platform_account(): array
{
    return [
        'merchant_id' => (string) PAYFAST_MERCHANT_ID,
        'merchant_key' => (string) PAYFAST_MERCHANT_KEY,
        'passphrase' => (string) PAYFAST_PASSPHRASE,
        'sandbox' => (bool) PAYFAST_SANDBOX,
    ];
}

/** Merchant credentials + mode to use for a mentor's student sales. */
function payfast_account(array $mentor): array
{
    if (PAYFAST_ALLOW_MENTOR_ACCOUNTS && !PAYFAST_SANDBOX && (int) ($mentor['payfast_live'] ?? 0) === 1
        && !empty($mentor['payfast_merchant_id']) && !empty($mentor['payfast_merchant_key'])) {
        $pass = '';
        try {
            $pass = (string) decrypt_secret($mentor['payfast_passphrase_enc'] ?? null);
        } catch (Throwable $e) {
            $pass = '';
        }
        return [
            'merchant_id' => $mentor['payfast_merchant_id'],
            'merchant_key' => $mentor['payfast_merchant_key'],
            'passphrase' => $pass,
            'sandbox' => false,
        ];
    }
    return [
        'merchant_id' => (string) PAYFAST_MERCHANT_ID,
        'merchant_key' => (string) PAYFAST_MERCHANT_KEY,
        'passphrase' => (string) PAYFAST_PASSPHRASE,
        'sandbox' => (bool) PAYFAST_SANDBOX,
    ];
}

function payfast_host(bool $sandbox): string
{
    return $sandbox ? 'sandbox.payfast.co.za' : 'www.payfast.co.za';
}

function payfast_process_url(bool $sandbox): string
{
    return 'https://' . payfast_host($sandbox) . '/eng/process';
}

/**
 * Checkout signature: fields in PayFast's documented order, empty values skipped,
 * values trimmed and urlencoded (spaces as '+'), passphrase appended only when non-empty.
 */
function payfast_checkout_signature(array $fields, string $passphrase): string
{
    $pairs = [];
    foreach ($fields as $k => $v) {
        if ($k === 'signature') {
            continue;
        }
        $v = trim((string) $v);
        if ($v === '') {
            continue;
        }
        $pairs[] = $k . '=' . urlencode($v);
    }
    $str = implode('&', $pairs);
    if (trim($passphrase) !== '') {
        $str .= '&passphrase=' . urlencode(trim($passphrase));
    }
    return md5($str);
}

/** ITN parameter string: every posted field in received order, except signature. */
function payfast_itn_param_string(array $post): string
{
    $pairs = [];
    foreach ($post as $k => $v) {
        if ($k === 'signature') {
            continue;
        }
        $pairs[] = $k . '=' . urlencode(trim(stripslashes((string) $v)));
    }
    return implode('&', $pairs);
}

function payfast_itn_signature_valid(array $post, string $passphrase): bool
{
    $str = payfast_itn_param_string($post);
    if (trim($passphrase) !== '') {
        $str .= '&passphrase=' . urlencode(trim($passphrase));
    }
    return isset($post['signature']) && hash_equals(md5($str), strtolower((string) $post['signature']));
}

/** Live mode only: the ITN must come from one of PayFast's hosts. */
function payfast_itn_ip_valid(): bool
{
    $hosts = ['www.payfast.co.za', 'sandbox.payfast.co.za', 'w1w.payfast.co.za', 'w2w.payfast.co.za'];
    $ips = [];
    foreach ($hosts as $h) {
        $list = gethostbynamel($h);
        if ($list) {
            $ips = array_merge($ips, $list);
        }
    }
    return in_array($_SERVER['REMOTE_ADDR'] ?? '', array_unique($ips), true);
}

/** Server-to-server confirmation with PayFast. */
function payfast_itn_server_confirm(string $paramString, bool $sandbox): bool
{
    $ch = curl_init('https://' . payfast_host($sandbox) . '/eng/query/validate');
    curl_setopt_array($ch, [
        CURLOPT_POST => true,
        CURLOPT_POSTFIELDS => $paramString,
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_HEADER => false,
        CURLOPT_SSL_VERIFYPEER => true,
        CURLOPT_CONNECTTIMEOUT => 15,
        CURLOPT_TIMEOUT => 30,
        CURLOPT_USERAGENT => 'MentorApp-ITN/1.0',
    ]);
    $resp = curl_exec($ch);
    curl_close($ch);
    return is_string($resp) && trim($resp) === 'VALID';
}

function payfast_amount_matches($expected, $gross): bool
{
    return abs((float) $expected - (float) $gross) <= 0.01;
}

/** Creates a unique payment reference like MA-12-AB12CD34. */
function payment_new_reference(int $mentorId): string
{
    for ($i = 0; $i < 5; $i++) {
        $ref = 'MA-' . $mentorId . '-' . random_code(8);
        if (!db_val('SELECT id FROM payments WHERE reference = ?', [$ref])) {
            return $ref;
        }
    }
    return 'MA-' . $mentorId . '-' . strtoupper(random_hex(6));
}

/**
 * Marks a payment COMPLETE and credits it exactly once (row lock inside a transaction).
 * Returns true when this call did the crediting.
 */
function payment_complete(int $paymentId, array $itnData): bool
{
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $p = db_one('SELECT * FROM payments WHERE id = ? FOR UPDATE', [$paymentId]);
        if (!$p || $p['credited_at'] !== null) {
            $pdo->commit();
            return false;
        }
        $student = db_one('SELECT * FROM students WHERE id = ?', [$p['student_id']]);
        if (!$student) {
            $pdo->rollBack();
            return false;
        }
        if ($p['kind'] === 'scan_pack') {
            student_credit($student, (int) $p['scans'], 'purchase', $p['reference'], $p['item_name']);
        } else {
            student_extend_subscription($student, (int) $p['days'], $p['item_name']);
        }
        db_exec(
            "UPDATE payments SET status = 'COMPLETE', pf_payment_id = ?, pf_status = ?, amount_gross = ?, credited_at = ?, updated_at = ? WHERE id = ?",
            [substr((string) ($itnData['pf_payment_id'] ?? ''), 0, 40), 'COMPLETE', $itnData['amount_gross'] ?? null, now(), now(), $paymentId]
        );
        $pdo->commit();
        return true;
    } catch (Throwable $e) {
        if ($pdo->inTransaction()) {
            $pdo->rollBack();
        }
        throw $e;
    }
}
