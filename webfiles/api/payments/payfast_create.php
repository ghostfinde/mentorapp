<?php
/**
 * POST payments/payfast_create.php { ...identity, kind: "scan_pack"|"subscription", item_id }
 * → { success, reference, sandbox, checkout_url, return_url, cancel_url }
 */
require_once __DIR__ . '/../lib/bootstrap.php';
require_once __DIR__ . '/../lib/student_commerce.php';
api_start();
require_method('POST');

if (empty(mentor_eft_config()['payfast_enabled'])) {
    fail('PAYMENT_UNAVAILABLE', 'Contact your mentor for available payment methods.', 503);
}

$mentor = api_mentor();
$student = api_student($mentor);
rate_limit_or_fail('paycreate', ['s' . $student['id']], 30, 3600, 'Too many payment attempts. Please wait a while.');

$kind = clean_str(input('kind', ''), 20);
$itemId = input_int('item_id');
if ($kind === 'scan_pack') {
    $item = db_one('SELECT * FROM scan_packs WHERE id = ? AND mentor_id = ? AND active = 1', [$itemId, $mentor['id']]);
    if (!$item) {
        fail('ITEM_NOT_FOUND', 'That scan pack is no longer available.', 404);
    }
    $name = $item['name'] . ' - ' . (int) $item['scans'] . ' scans';
    $scans = (int) $item['scans'];
    $days = 0;
} elseif ($kind === 'subscription') {
    $item = db_one('SELECT * FROM subscription_plans WHERE id = ? AND mentor_id = ? AND active = 1', [$itemId, $mentor['id']]);
    if (!$item) {
        fail('ITEM_NOT_FOUND', 'That plan is no longer available.', 404);
    }
    $name = $item['name'];
    $scans = 0;
    $days = (int) $item['days'];
} else {
    fail('BAD_INPUT', 'Unknown purchase type.', 400);
}
$price = $kind === 'scan_pack' ? student_checkout_price($item, 'ZAR') : $item['price_zar'];
if ($price === null) {
    fail('RAND_PRICE_UNAVAILABLE', 'Rand pricing is temporarily unavailable.', 503);
}
$amount = round((float) $price, 2);
if ($amount < 5.00) {
    fail('BAD_INPUT', 'This item cannot be bought online (PayFast minimum is R5).', 400);
}

$acct = payfast_account($mentor);
$ref = payment_new_reference((int) $mentor['id']);
db_exec(
    "INSERT INTO payments (mentor_id, student_id, reference, provider, kind, item_id, item_name, amount, scans, days, status, sandbox, created_at, updated_at)
     VALUES (?, ?, ?, 'payfast', ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)",
    [$mentor['id'], $student['id'], $ref, $kind, $item['id'], substr($name, 0, 100), $amount, $scans, $days, $acct['sandbox'] ? 1 : 0, now(), now()]
);

ok([
    'reference' => $ref,
    'sandbox' => $acct['sandbox'],
    'checkout_url' => site_url('pay/payfast.php?ref=' . rawurlencode($ref)),
    'return_url' => site_url('pay/return.php'),
    'cancel_url' => site_url('pay/cancel.php'),
]);
