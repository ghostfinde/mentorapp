<?php
/**
 * Legacy: POST messages/delete_message.php { message_id, license_key } (MessageDetailActivity).
 * Hides the message for the licence on its activated device.
 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$key = clean_str(input('license_key', ''), 64);
$id = input_int('message_id');
$r = license_lookup($key);
if ($r['status'] === 'expired') {
    fail('LICENSE_EXPIRED', 'Your licence has expired.', 403);
}
if ($r['status'] !== 'ok') {
    fail('LICENSE_INVALID', 'Licence not valid.', 403);
}
$license = $r['license'];
if (!license_matches_device($license, request_device_id())) {
    fail('LICENSE_DEVICE', 'This licence can only be used on the device where it was first activated.', 403);
}
$mentor = find_mentor((int) $license['mentor_id']);
if (!$mentor || $id <= 0 || !inbox_messages($mentor, null, $license, $id, 1)) {
    fail('NOT_FOUND', 'Message not found.', 404);
}
inbox_set_state($id, 'l' . $license['id'], null, true);
ok(['message' => 'Message deleted']);
