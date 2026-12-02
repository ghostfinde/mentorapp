<?php
/** GET community/get_feed.php?user_id=&limit=&offset= → { success, data: [post] } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$viewer = (int) ($_GET['user_id'] ?? 0);
$limit = max(1, min(50, (int) ($_GET['limit'] ?? 20)));
$offset = max(0, (int) ($_GET['offset'] ?? 0));
$mentorId = $viewer > 0 ? community_user_mentor($viewer) : legacy_mentor_scope();

$sql = 'SELECT p.*, cp.username, cp.display_name, cp.avatar_path, cp.verified,
               (SELECT COUNT(*) FROM community_likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked
        FROM community_posts p JOIN community_profiles cp ON cp.user_id = p.user_id';
$params = [$viewer];
if ($mentorId !== null) {
    $sql .= ' WHERE p.mentor_id = ?';
    $params[] = $mentorId;
}
$sql .= ' ORDER BY p.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset;

$data = [];
foreach (db_all($sql, $params) as $r) {
    $data[] = community_post_json($r, $viewer);
}
ok(['data' => $data]);
