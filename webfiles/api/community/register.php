<?php
/** POST community/register.php { user_id, username, display_name, recovery_email? } → { success, message } */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

rate_limit_or_fail('community_reg', ['ip:' . client_ip()], 20, 3600);
$uid = input_int('user_id');
$username = strtolower(clean_str(input('username', ''), 40));
$display = clean_str(input('display_name', ''), 60);
$recovery = strtolower(clean_str(input('recovery_email', ''), 190));

if ($uid <= 0 || !db_val("SELECT id FROM users WHERE id = ? AND status = 'active'", [$uid])) {
    community_fail('Please log in to your account first.');
}
$auth = auth_user();
if ($auth && (int) $auth['id'] !== $uid) {
    community_fail('You can only create a profile for your own account.');
}
if (!preg_match('/^[a-z0-9_.]{3,30}$/', $username)) {
    community_fail('Username must be 3-30 letters, numbers, dots or underscores.');
}
if ($recovery !== '' && !filter_var($recovery, FILTER_VALIDATE_EMAIL)) {
    community_fail('Recovery email is not valid.');
}
$existing = community_profile($uid);
if ($existing) {
    if ($existing['username'] === $username) {
        ok(['message' => 'Welcome back!', 'user_id' => $uid, 'username' => $username]);
    }
    community_fail('You already have a community profile (@' . $existing['username'] . ').');
}
if (db_val('SELECT user_id FROM community_profiles WHERE username = ?', [$username])) {
    community_fail('Username already taken.');
}
db_exec(
    'INSERT INTO community_profiles (user_id, username, display_name, recovery_email, created_at) VALUES (?, ?, ?, ?, ?)',
    [$uid, $username, $display !== '' ? $display : $username, $recovery !== '' ? $recovery : null, now()]
);
ok(['message' => 'Community account created', 'user_id' => $uid, 'username' => $username]);
