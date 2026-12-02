<?php
/**
 * Legacy: POST update_subscription.php { userId, expiryDate, apiKey } → { success, message }
 * Subscriptions are now granted only by verified PayFast payments (or the mentor), so a client
 * cannot set its own expiry. This answers with the current server-side state instead.
 */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();

$uid = input_int('userId');
$u = auth_user();
if ($u) {
    $uid = (int) $u['id'];
}
$exp = $uid > 0 ? db_val('SELECT MAX(subscription_expires_at) FROM students WHERE user_id = ?', [$uid]) : null;
if ($exp && strtotime($exp) > time()) {
    ok(['message' => 'Subscription is active until ' . $exp . '.']);
}
json_out(['success' => false, 'message' => 'Subscriptions are activated by payment in the app. No change was made.', 'error' => 'MANAGED_BY_SERVER'], 200);
