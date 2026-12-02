<?php
/**
 * POST scans/refund.php { ...identity, scan_id } → { success, balance }
 * Refunds a charged scan of THIS student once, only if it was charged in the last 24 hours.
 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$mentor = api_mentor();
$student = api_student($mentor);
$scanId = input_int('scan_id');
if ($scanId <= 0) {
    fail('BAD_INPUT', 'scan_id is required.', 400);
}
rate_limit_or_fail('refund', ['s' . $student['id']], 5, 86400, 'Too many refunds today.');

$n = db_exec(
    'UPDATE scan_logs SET refunded = 1 WHERE id = ? AND mentor_id = ? AND student_id = ? AND charged = 1 AND refunded = 0 AND created_at > ?',
    [$scanId, $mentor['id'], $student['id'], date('Y-m-d H:i:s', time() - 86400)]
);
if ($n !== 1) {
    fail('NOT_REFUNDABLE', 'That scan cannot be refunded.', 404);
}
student_credit($student, 1, 'refund', 'scan:' . $scanId);
ok(['balance' => student_balance((int) $student['id'])]);
