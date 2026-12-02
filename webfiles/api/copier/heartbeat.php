<?php
/**
 * POST api/copier/heartbeat.php  (MT5 EA → server, every N seconds)
 * Body: { token?, product_api_code?, ea_version, account, server, broker, positions, pending, queued, connected }
 * → { success, server_time, token_name, product: {name, api_code} | null }
 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$auth = copier_auth();
$tok = $auth['token'];
$b = body();
$info = [];
foreach (['ea_version' => 20, 'account' => 30, 'server' => 80, 'broker' => 80] as $k => $max) {
    $info[$k] = clean_str($b[$k] ?? '', $max);
}
foreach (['positions', 'pending', 'queued'] as $k) {
    $info[$k] = isset($b[$k]) && is_numeric($b[$k]) ? (int) $b[$k] : null;
}
$info['connected'] = !empty($b['connected']);
db_exec('UPDATE copier_tokens SET last_heartbeat_at = ?, last_ip = ?, last_info = ? WHERE id = ?', [now(), client_ip(), json_encode($info), $tok['id']]);
$product = copier_product($auth['mentor'], $tok, clean_str($b['product_api_code'] ?? '', 40));
ok([
    'server_time' => now(),
    'token_name' => $tok['name'],
    'product' => $product ? ['name' => $product['name'], 'api_code' => $product['api_code']] : null,
]);
