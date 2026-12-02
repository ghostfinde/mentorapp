<?php
/** GET community/check_username.php?username= → { success, available } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$u = strtolower(clean_str($_GET['username'] ?? '', 40));
if (!preg_match('/^[a-z0-9_.]{3,30}$/', $u)) {
    json_out(['success' => false, 'available' => false, 'error' => 'Use 3-30 letters, numbers, dots or underscores.'], 200);
}
$reserved = ['admin', 'support', 'mentor', 'mentorapp', 'moderator', 'system'];
$taken = in_array($u, $reserved, true) || db_val('SELECT user_id FROM community_profiles WHERE username = ?', [$u]);
ok(['available' => !$taken]);
