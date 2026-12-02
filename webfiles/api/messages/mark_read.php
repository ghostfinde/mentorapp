<?php
/** POST messages/mark_read.php { ...identity, license_key, message_id | all:true } → { success } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$mentor = api_mentor();
$student = api_student($mentor);
$license = api_optional_license($mentor);
$key = 's' . $student['id'];

if (input_bool('all')) {
    foreach (inbox_messages($mentor, $student, $license, null, 500) as $r) {
        if ((int) ($r['s_read'] ?? 0) !== 1) {
            inbox_set_state((int) $r['id'], $key, true, null);
        }
    }
    ok();
}
$id = input_int('message_id');
if ($id <= 0 || !inbox_messages($mentor, $student, $license, $id, 1)) {
    fail('NOT_FOUND', 'Message not found.', 404);
}
inbox_set_state($id, $key, true, null);
ok();
