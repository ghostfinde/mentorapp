<?php
/**
 * Legacy: POST login_user.php { email, password, api_key, device_id } (Retrofit LoginRequest)
 * → LoginResponse { success, message, id, token, user: {id, name, email, mentor_id, created_at, device_registered},
 *                   license_key, subscription_expiry }
 * Wrong credentials → 401.
 */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();
require_method('POST');

$email = strtolower(clean_str(input('email', ''), 190));
rate_limit_or_fail('auth_ip', ['ip:' . client_ip()], (int) AUTH_IP_LIMIT_PER_15MIN, 900, 'Too many login attempts from this network. Please wait 15 minutes and try again.');
rate_limit_or_fail('auth_em', ['em:' . $email], (int) AUTH_LIMIT_PER_15MIN, 900, 'Too many login attempts. Please wait 15 minutes and try again.');

$password = (string) input('password', '');
$deviceId = request_device_id();
$u = $email !== '' ? db_one('SELECT * FROM users WHERE email = ?', [$email]) : null;
if (!$u || !password_verify($password, $u['password_hash'])) {
    json_out(['success' => false, 'error' => 'Invalid email or password.', 'message' => 'Invalid email or password.'], 401);
}
if ($u['status'] !== 'active') {
    json_out(['success' => false, 'error' => 'This account is disabled.', 'message' => 'This account is disabled.'], 403);
}
if (password_needs_rehash($u['password_hash'], PASSWORD_DEFAULT)) {
    db_exec('UPDATE users SET password_hash = ? WHERE id = ?', [password_hash($password, PASSWORD_DEFAULT), $u['id']]);
}
db_exec('UPDATE users SET last_login_at = ? WHERE id = ?', [now(), $u['id']]);
$token = auth_issue_token((int) $u['id'], valid_device_id($deviceId) ? $deviceId : null);

$lic = db_one("SELECT license_key FROM licenses WHERE (user_id = ? OR user_email = ?) AND status = 'active' ORDER BY id DESC LIMIT 1", [$u['id'], $u['email']]);
$sub = db_val('SELECT MAX(subscription_expires_at) FROM students WHERE user_id = ? AND subscription_expires_at > ?', [$u['id'], now()]);

ok([
    'message' => 'Login successful',
    'id' => (int) $u['id'],
    'token' => $token,
    'user' => [
        'id' => (int) $u['id'],
        'name' => $u['name'],
        'email' => $u['email'],
        'mentor_id' => $u['mentor_ref'],
        'created_at' => $u['created_at'],
        'device_registered' => valid_device_id($deviceId),
    ],
    'license_key' => $lic ? $lic['license_key'] : null,
    'subscription_expiry' => $sub ?: null,
]);
