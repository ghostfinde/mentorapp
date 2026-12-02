<?php
/** POST community/like_post.php { post_uuid, user_id, action: like|unlike } → { success, like_count } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$uid = input_int('user_id');
if (!community_profile($uid)) {
    community_fail('Create your community profile first.');
}
$post = db_one('SELECT id FROM community_posts WHERE post_uuid = ?', [clean_str(input('post_uuid', ''), 64)]);
if (!$post) {
    community_fail('Post not found.');
}
$pid = (int) $post['id'];
if (clean_str(input('action', 'like'), 10) === 'unlike') {
    db_exec('DELETE FROM community_likes WHERE post_id = ? AND user_id = ?', [$pid, $uid]);
} else {
    db_exec('INSERT IGNORE INTO community_likes (post_id, user_id, created_at) VALUES (?, ?, ?)', [$pid, $uid, now()]);
}
db_exec('UPDATE community_posts SET like_count = (SELECT COUNT(*) FROM community_likes WHERE post_id = ?) WHERE id = ?', [$pid, $pid]);
ok(['like_count' => (int) db_val('SELECT like_count FROM community_posts WHERE id = ?', [$pid])]);
