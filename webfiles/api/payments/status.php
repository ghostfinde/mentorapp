<?php
/** GET payments/status.php?reference=... → { success, status, message, balance? } (only the buyer) */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$student = api_student($mentor);
$ref = clean_str(input('reference', ''), 40);
$p = $ref !== '' ? db_one('SELECT * FROM payments WHERE reference = ? AND mentor_id = ?', [$ref, $mentor['id']]) : null;
if (!$p || (int) $p['student_id'] !== (int) $student['id']) {
    fail('NOT_FOUND', 'Payment not found.', 404);
}

$messages = [
    'PENDING' => 'Waiting for PayFast to confirm your payment.',
    'COMPLETE' => $p['kind'] === 'scan_pack'
        ? 'Payment received. ' . (int) $p['scans'] . ' scans were added to your balance.'
        : 'Payment received. Your ' . $p['item_name'] . ' access is active.',
    'FAILED' => 'The payment did not go through. You were not charged.',
    'CANCELLED' => 'The payment was cancelled.',
];
$out = ['status' => $p['status'], 'message' => $messages[$p['status']] ?? ''];
if ($p['status'] === 'COMPLETE') {
    $out['balance'] = student_balance((int) $student['id']);
}
ok($out);
