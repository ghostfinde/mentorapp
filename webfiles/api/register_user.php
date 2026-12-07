<?php
/**
 * Legacy: POST register_user.php { name, email, password, mentor_id?, api_key, device_id }
 * → { success, message, id, device_registered } (null fields are omitted: the app reads them with Gson's asString)
 * Existing email → 409 with an error containing "already exists".
 */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();
require_method('POST');

rate_limit_or_fail('auth_ip', ['ip:' . client_ip()], (int) AUTH_IP_LIMIT_PER_15MIN, 900, 'Too many attempts from this network. Please wait 15 minutes and try again.');

$name = clean_str(input('name', ''), 120);
$email = strtolower(clean_str(input('email', ''), 190));
$password = (string) input('password', '');
$mentorRef = clean_str(input('mentor_id', ''), 40);
$deviceId = request_device_id();
if ($deviceId === '') {
    $deviceId = clean_str(input('deviceId', input('device', '')), 64);
}
if ($mentorRef === '') {
    $mentorRef = request_mentor_code();
}

if ($name === '') {
    json_out(['success' => false, 'error' => 'Please enter your name.', 'message' => 'Please enter your name.'], 400);
}
if (!filter_var($email, FILTER_VALIDATE_EMAIL)) {
    json_out(['success' => false, 'error' => 'Please enter a valid email address.', 'message' => 'Please enter a valid email address.'], 400);
}
if (strlen($password) < 6 || strlen($password) > 200) {
    json_out(['success' => false, 'error' => 'Password must be at least 6 characters.', 'message' => 'Password must be at least 6 characters.'], 400);
}
if (db_val('SELECT id FROM users WHERE email = ?', [$email])) {
    json_out(['success' => false, 'error' => 'An account with this email already exists.', 'message' => 'An account with this email already exists.'], 409);
}

db_exec(
    'INSERT INTO users (name, email, password_hash, mentor_ref, status, created_at) VALUES (?, ?, ?, ?, ?, ?)',
    [$name, $email, password_hash($password, PASSWORD_DEFAULT), $mentorRef !== '' ? normalise_mentor_code($mentorRef) : null, 'active', now()]
);
$uid = db_insert_id();

$out = ['success' => true, 'message' => 'Registration successful', 'id' => $uid, 'device_registered' => valid_device_id($deviceId)];
// A licence the mentor already issued to this email is linked and returned.
$lic = db_one("SELECT license_key FROM licenses WHERE user_email = ? AND status = 'active' ORDER BY id DESC LIMIT 1", [$email]);
if ($lic) {
    db_exec('UPDATE licenses SET user_id = ? WHERE user_email = ? AND user_id IS NULL', [$uid, $email]);
    $key = license_key_for_account($uid, $email, $deviceId);
    if ($key !== null) {
        $out['license_key'] = $key;
    }
}
json_out($out, 200);
