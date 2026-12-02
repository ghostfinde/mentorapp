<?php
/** GET community/get_comments.php?post_uuid= → { success, data: [comment] } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$post = db_one('SELECT id FROM community_posts WHERE post_uuid = ?', [clean_str($_GET['post_uuid'] ?? '', 64)]);
if (!$post) {
    community_fail('Post not found.');
}
$rows = db_all(
    'SELECT c.*, cp.username, cp.display_name, cp.avatar_path FROM community_comments c
     JOIN community_profiles cp ON cp.user_id = c.user_id WHERE c.post_id = ? ORDER BY c.id ASC LIMIT 200',
    [$post['id']]
);
$data = [];
foreach ($rows as $r) {
    $data[] = [
        'comment_uuid' => $r['comment_uuid'],
        'post_uuid' => clean_str($_GET['post_uuid'], 64),
        'user_id' => (int) $r['user_id'],
        'username' => $r['username'],
        'display_name' => $r['display_name'] ?: $r['username'],
        'avatar_url' => upload_url($r['avatar_path']),
        'content' => $r['content'],
        'created_at' => $r['created_at'],
        'timestamp' => epoch_ms($r['created_at']),
    ];
}
ok(['data' => $data]);
