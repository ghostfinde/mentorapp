<?php
/** POST scans/consume.php { ...identity, feature } → { success, balance } or 402 NO_BALANCE */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$mentor = api_mentor();
$student = api_student($mentor);
$feature = preg_replace('/[^a-z0-9_.-]/', '', strtolower(clean_str(input('feature', 'feature'), 30)));
if ($feature === '') {
    $feature = 'feature';
}
if (!student_debit_one($student, 'consume', $feature)) {
    fail('NO_BALANCE', 'You have no scans left. Top up in the Scan Store.', 402, ['balance' => 0]);
}
db_exec(
    'INSERT INTO scan_logs (mentor_id, student_id, source, success, charged, created_at) VALUES (?, ?, ?, 1, 1, ?)',
    [$mentor['id'], $student['id'], substr('consume:' . $feature, 0, 40), now()]
);
ok(['balance' => student_balance((int) $student['id'])]);
