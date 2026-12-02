<?php
/** GET subscriptions/status.php → { success, subscription: null | { type, expires_at, days_left } } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$student = api_student($mentor);
ok(['subscription' => student_subscription($student)]);
