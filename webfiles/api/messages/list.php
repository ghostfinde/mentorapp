<?php
/** GET messages/list.php?license_key= → { success, unread, messages: [...] } newest first */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$student = api_student($mentor);
$license = api_optional_license($mentor);

$out = [];
$unread = 0;
foreach (inbox_messages($mentor, $student, $license) as $r) {
    $m = inbox_format($r, $mentor, $license);
    if (!$m['is_read']) {
        $unread++;
    }
    $out[] = $m;
}
ok(['unread' => $unread, 'messages' => $out]);
