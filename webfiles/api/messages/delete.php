<?php
/** POST messages/delete.php { ...identity, license_key, message_id } → { success } (hides it for this student) */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$mentor = api_mentor();
$student = api_student($mentor);
$license = api_optional_license($mentor);
$id = input_int('message_id');
if ($id <= 0 || !inbox_messages($mentor, $student, $license, $id, 1)) {
    fail('NOT_FOUND', 'Message not found.', 404);
}
inbox_set_state($id, 's' . $student['id'], null, true);
ok();
