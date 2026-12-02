<?php
/**
 * POST api/copier/push.php  (MT5 EA → server)
 * Headers: X-Copier-Token: mac_... (or Authorization: Bearer mac_..., or "token" in the body)
 * Body: { "product_api_code": "" , "ea_version": "1.00",
 *         "events": [ { "event": "open|modify|close", "ticket": 123, "symbol": "XAUUSD", "type": "BUY|SELL|BUY_LIMIT|...",
 *                       "volume": 0.10, "price": 2650.5, "sl": 2640, "tp": 2670, "comment": "", "time": "2026.11.28 10:00:00",
 *                       "age_seconds": 3 } ] }
 * A single event object (without "events") is also accepted.
 * → { success, product: {name, api_code}, results: [ { ticket, event, status, signal_id, message } ] }
 * status: published|pending|filled|duplicate|updated|closed|cancelled|ignored|unknown|error — the EA only retries on HTTP failure.
 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');

$auth = copier_auth();
$tok = $auth['token'];
$mentor = $auth['mentor'];
$b = body();
$events = isset($b['events']) && is_array($b['events']) ? $b['events'] : (isset($b['event']) ? [$b] : []);
if (!$events) {
    fail('BAD_INPUT', 'No events in the request.', 400);
}
if (count($events) > 50) {
    fail('BAD_INPUT', 'Send at most 50 events per request.', 400);
}
$product = copier_product($mentor, $tok, clean_str($b['product_api_code'] ?? '', 40));
if (!$product) {
    fail('NO_PRODUCT', 'No signal product found. Create a product in the dashboard or fix ProductApiCode.', 404);
}

$results = [];
foreach ($events as $ev) {
    $results[] = is_array($ev)
        ? copier_handle_event($mentor, $tok, $product, $ev)
        : ['ticket' => '0', 'event' => '', 'status' => 'error', 'signal_id' => null, 'message' => 'Event must be an object'];
}
db_exec('UPDATE copier_tokens SET last_heartbeat_at = ?, last_ip = ? WHERE id = ?', [now(), client_ip(), $tok['id']]);
ok(['product' => ['name' => $product['name'], 'api_code' => $product['api_code']], 'results' => $results]);
