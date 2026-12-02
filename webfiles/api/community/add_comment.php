<?php
/** POST community/add_comment.php { post_uuid, user_id, content, comment_uuid? } → { success, comment_uuid, comment_count } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$uid = input_int('user_id');
if (!community_profile($uid)) {
    community_fail('Create your community profile first.');
}
rate_limit_or_fail('community_comment', ['u' . $uid], 60, 3600, 'You are commenting too fast.');
$post = db_one('SELECT id FROM community_posts WHERE post_uuid = ?', [clean_str(input('post_uuid', ''), 64)]);
if (!$post) {
    community_fail('Post not found.');
}
$content = clean_str(input('content', ''), 1000);
if ($content === '') {
    community_fail('Please write a comment.');
}
$cuuid = clean_str(input('comment_uuid', ''), 64);
if (!preg_match('/^[A-Za-z0-9-]{8,64}$/', $cuuid)) {
    $cuuid = random_hex(16);
}
db_exec('INSERT IGNORE INTO community_comments (comment_uuid, post_id, user_id, content, created_at) VALUES (?, ?, ?, ?, ?)', [$cuuid, $post['id'], $uid, $content, now()]);
db_exec('UPDATE community_posts SET comment_count = (SELECT COUNT(*) FROM community_comments WHERE post_id = ?) WHERE id = ?', [$post['id'], $post['id']]);
ok(['comment_uuid' => $cuuid, 'comment_count' => (int) db_val('SELECT comment_count FROM community_posts WHERE id = ?', [$post['id']])]);
