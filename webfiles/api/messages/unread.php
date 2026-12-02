<?php
/** GET messages/unread.php?license_key= → { success, count, has_urgent, latest_id, latest_subject } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$student = api_student($mentor);
$license = api_optional_license($mentor);

$count = 0;
$urgent = false;
$latestId = 0;
$latestSubject = '';
foreach (inbox_messages($mentor, $student, $license, null, 200) as $r) {
    if ((int) ($r['s_read'] ?? 0) === 1) {
        continue;
    }
    $count++;
    if ($r['priority'] === 'urgent') {
        $urgent = true;
    }
    if ((int) $r['id'] > $latestId) {
        $latestId = (int) $r['id'];
        $latestSubject = $r['subject'];
    }
}
ok(['count' => $count, 'has_urgent' => $urgent, 'latest_id' => $latestId, 'latest_subject' => $latestSubject]);
