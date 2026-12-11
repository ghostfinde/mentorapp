<?php
/**
 * Legacy: GET signals.php?apiKey=<product api_code>[&symbol=] or ?licenseKey=<key>[&symbol=]
 * → SignalsResponse { success, signals: [Signal] } (latest 50, newest first)
 */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();

function signals_fail(string $msg): void
{
    json_out(['success' => false, 'signals' => [], 'error' => $msg], 200);
}

$scope = legacy_mentor_scope();
$product = null;
$lk = clean_str($_GET['licenseKey'] ?? ($_GET['license_key'] ?? ''), 64);
$api = clean_str($_GET['apiKey'] ?? ($_GET['api_code'] ?? ''), 40);

if ($lk !== '') {
    $r = license_lookup($lk, $scope);
    if ($r['status'] === 'expired') {
        signals_fail('License expired');
    }
    if ($r['status'] !== 'ok') {
        signals_fail('Invalid license key');
    }
    if (!license_matches_device($r['license'], request_device_id())) {
        signals_fail('This licence can only be used on the device where it was first activated.');
    }
    if ((int) $r['license']['requires_subscription'] === 1
        && !license_subscription_active((int) $r['license']['mentor_id'], request_device_id())) {
        signals_fail('An active subscription is required for this licence.');
    }
    $product = product_find_by_id((int) $r['license']['product_id'], null);
} elseif ($api !== '') {
    $product = product_find_by_api_code($api, $scope);
    if ($product && !license_product_matches_device($product, request_device_id())) {
        signals_fail('Activate a licence for this product on this device to receive signals.');
    }
}
if (!$product) {
    signals_fail('Invalid API key');
}
$mentor = find_mentor((int) $product['mentor_id']);
if (!$mentor || $mentor['status'] !== 'active' || (int) $mentor['mod_signals'] !== 1) {
    signals_fail('Signals are not available');
}

$symbol = strtoupper(preg_replace('/[^A-Za-z0-9._#-]/', '', clean_str($_GET['symbol'] ?? '', 40)));
// Only open market orders are published: the app executes every signal it sees as a market BUY/SELL.
$sql = "SELECT * FROM signals WHERE product_id = ? AND status = 'open' AND type IN ('BUY', 'SELL')";
$params = [$product['id']];
if ($symbol !== '') {
    $sql .= ' AND symbol = ?';
    $params[] = $symbol;
}
$sql .= ' ORDER BY id DESC LIMIT 50';

$out = [];
foreach (db_all($sql, $params) as $s) {
    $out[] = signal_json($s, $product);
}
ok(['signals' => $out]);
