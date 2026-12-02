<?php
/** GET scans/balance.php → { success, balance, free_remaining, total_used } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$student = api_student($mentor);
$s = db_one('SELECT balance, total_used FROM students WHERE id = ?', [$student['id']]);
ok([
    'balance' => (int) $s['balance'],
    'free_remaining' => student_free_remaining($student),
    'total_used' => (int) $s['total_used'],
]);
