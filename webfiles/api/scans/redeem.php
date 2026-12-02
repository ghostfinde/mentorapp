<?php
/** POST scans/redeem.php { ...identity, code } → { success, scans, balance } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$mentor = api_mentor();
$student = api_student($mentor);

// Per device (strict) and per IP (looser: a whole webinar may share one Wi-Fi).
rate_limit_or_fail('redeem_dev', ['dev:' . request_device_id()], (int) REDEEM_LIMIT_PER_HOUR, 3600,
    'Too many code attempts. Please wait an hour and try again.');
rate_limit_or_fail('redeem_ip', ['ip:' . client_ip()], (int) REDEEM_IP_LIMIT_PER_HOUR, 3600,
    'Too many code attempts from this network. Please wait a while and try again.');

$code = strtoupper(preg_replace('/[^A-Za-z0-9-]/', '', clean_str(input('code', ''), 40)));
if ($code === '') {
    fail('CODE_NOT_FOUND', 'Enter the code from your mentor.', 404);
}

$pdo = db();
$pdo->beginTransaction();
try {
    $rc = db_one('SELECT * FROM redeem_codes WHERE code = ? FOR UPDATE', [$code]);
    if (!$rc || (int) $rc['revoked'] === 1) {
        $pdo->rollBack();
        fail('CODE_NOT_FOUND', 'That code was not found. Check it and try again.', 404);
    }
    if ((int) $rc['mentor_id'] !== (int) $mentor['id']) {
        $pdo->rollBack();
        fail('CODE_OTHER_MENTOR', 'That code belongs to a different mentor.', 403);
    }
    if ($rc['expires_at'] !== null && strtotime($rc['expires_at']) < time()) {
        $pdo->rollBack();
        fail('CODE_EXPIRED', 'That code has expired.', 410);
    }
    if (db_val('SELECT id FROM redeem_uses WHERE code_id = ? AND student_id = ?', [$rc['id'], $student['id']])) {
        $pdo->rollBack();
        fail('CODE_USED', 'You have already redeemed this code.', 409);
    }
    if ((int) $rc['uses'] >= max(1, (int) $rc['max_uses'])) {
        $pdo->rollBack();
        fail('CODE_USED', 'That code has already been used.', 409);
    }
    db_exec('INSERT INTO redeem_uses (code_id, student_id, created_at) VALUES (?, ?, ?)', [$rc['id'], $student['id'], now()]);
    db_exec('UPDATE redeem_codes SET uses = uses + 1 WHERE id = ?', [$rc['id']]);
    student_credit($student, (int) $rc['scans'], 'redeem', $rc['code']);
    $pdo->commit();
} catch (ApiError $e) {
    throw $e;
} catch (Throwable $e) {
    if ($pdo->inTransaction()) {
        $pdo->rollBack();
    }
    throw $e;
}
ok(['scans' => (int) $rc['scans'], 'balance' => student_balance((int) $student['id'])]);
