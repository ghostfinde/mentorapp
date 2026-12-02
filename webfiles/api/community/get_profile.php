<?php
/** GET community/get_profile.php?user_id=[&viewer_id=] → { success, data: {...} } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$uid = (int) ($_GET['user_id'] ?? 0);
$viewer = (int) ($_GET['viewer_id'] ?? 0);
$p = community_profile($uid);
if (!$p) {
    community_fail('Profile not found.');
}
ok(['data' => [
    'user_id' => $uid,
    'username' => $p['username'],
    'display_name' => $p['display_name'] ?: $p['username'],
    'bio' => (string) $p['bio'],
    'trading_style' => $p['trading_style'],
    'avatar_url' => upload_url($p['avatar_path']),
    'verified' => (int) $p['verified'],
    'follower_count' => (int) db_val('SELECT COUNT(*) FROM community_follows WHERE following_id = ?', [$uid]),
    'following_count' => (int) db_val('SELECT COUNT(*) FROM community_follows WHERE follower_id = ?', [$uid]),
    'post_count' => (int) db_val('SELECT COUNT(*) FROM community_posts WHERE user_id = ?', [$uid]),
    'is_following' => $viewer > 0 && db_val('SELECT 1 FROM community_follows WHERE follower_id = ? AND following_id = ?', [$viewer, $uid]) ? 1 : 0,
    'created_at' => $p['created_at'],
]]);
