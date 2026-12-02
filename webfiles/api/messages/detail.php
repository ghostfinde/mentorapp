<?php
/** GET messages/detail.php?id=&license_key= → { success, message } and marks it read */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$student = api_student($mentor);
$license = api_optional_license($mentor);
$id = input_int('id');
$rows = $id > 0 ? inbox_messages($mentor, $student, $license, $id, 1) : [];
if (!$rows) {
    fail('NOT_FOUND', 'Message not found.', 404);
}
inbox_set_state($id, 's' . $student['id'], true, null);
$msg = inbox_format($rows[0], $mentor, $license);
$msg['is_read'] = true;
ok(['message' => $msg]);
