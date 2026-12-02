<?php
/**
 * Legacy: GET check_subscription.php?user_id=&api_key= → { success, is_active, subscription_expiry }
 * Scoped to the X-Mentor-Code mentor when sent; otherwise the account's latest subscription.
 */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();

$uid = (int) ($_GET['user_id'] ?? 0);
$u = auth_user();
if ($u) {
    $uid = (int) $u['id'];
}
if ($uid <= 0) {
    json_out(['success' => false, 'is_active' => false, 'error' => 'user_id is required'], 200);
}
$scope = legacy_mentor_scope();
$sql = 'SELECT MAX(subscription_expires_at) FROM students WHERE user_id = ?';
$params = [$uid];
if ($scope !== null) {
    $sql .= ' AND mentor_id = ?';
    $params[] = $scope;
}
$exp = db_val($sql, $params);
$active = $exp && strtotime($exp) > time();
ok(['is_active' => (bool) $active, 'subscription_expiry' => $exp ?: null]);
