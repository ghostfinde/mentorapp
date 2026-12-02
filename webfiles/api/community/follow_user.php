<?php
/** POST community/follow_user.php { follower_id, following_id, action: follow|unfollow } → { success, follower_count } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$follower = input_int('follower_id');
$following = input_int('following_id');
if (!community_profile($follower) || !community_profile($following)) {
    community_fail('Profile not found.');
}
if ($follower === $following) {
    community_fail("You can't follow yourself.");
}
if (clean_str(input('action', 'follow'), 10) === 'unfollow') {
    db_exec('DELETE FROM community_follows WHERE follower_id = ? AND following_id = ?', [$follower, $following]);
} else {
    db_exec('INSERT IGNORE INTO community_follows (follower_id, following_id, created_at) VALUES (?, ?, ?)', [$follower, $following, now()]);
}
ok(['follower_count' => (int) db_val('SELECT COUNT(*) FROM community_follows WHERE following_id = ?', [$following])]);
