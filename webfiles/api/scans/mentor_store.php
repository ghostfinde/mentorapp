<?php
require_once __DIR__ . '/../lib/bootstrap.php';
require_once __DIR__ . '/../lib/student_commerce.php';

api_start();
header('Cache-Control: no-store');
$mentor = api_mentor();
$mid = (int) $mentor['id'];
$action = clean_str(input('action', 'catalog'), 24);
$kind = input('order_kind') === 'licence' ? 'licence' : 'scan';
$supportsUsd = input_bool('supports_usd');
$requestedCurrency = input('currency');
$currency = $requestedCurrency ?? 'ZAR';
if (!in_array($currency, ['ZAR', 'USD'], true) || ($currency === 'USD' && !$supportsUsd)) {
    fail('BAD_INPUT', 'Choose a supported checkout currency.');
}
if (!student_commerce_installed()) {
    if ($action === 'catalog') {
        ok(['available' => false]);
    }
    fail('UNAVAILABLE', 'Mentor checkout is not available right now.', 503);
}

if ($action === 'catalog') {
    require_method('GET');
    $config = scan_checkout_config($mid);
    $methods = scan_checkout_currency_methods($config, $currency);
    $packId = input_int('pack_id');
    if ($packId <= 0) {
        $catalog = ['available' => (bool) $methods];
        if ($kind === 'licence') {
            $offersZar = $requestedCurrency !== 'USD' && scan_checkout_currency_methods($config, 'ZAR');
            $offersUsd = $supportsUsd && $requestedCurrency !== 'ZAR' && scan_checkout_currency_methods($config, 'USD');
            $catalog = ['available' => $offersZar || $offersUsd, 'products' => []];
            if ($catalog['available']) {
                foreach (student_licence_products($mentor) as $product) {
                    $product['price_zar'] = $offersZar ? student_checkout_price($product, 'ZAR') : null;
                    $product['price_usd'] = $offersUsd ? student_checkout_price($product, 'USD') : null;
                    if ($product['price_zar'] !== null || $product['price_usd'] !== null) {
                        $catalog['products'][] = $product;
                    }
                }
            }
        }
        ok($catalog);
    }
    $pack = student_checkout_item($mentor, $packId, $kind);
    if (!$pack) {
        fail('ITEM_NOT_FOUND', 'That item is no longer available.', 404);
    }
    ok(['available' => (bool) $methods, 'quote' => scan_checkout_quote($pack, $config, $currency)]);
}

if ($action === 'licence_activation') {
    require_method('GET');
    $user = auth_user();
    if (!$user) {
        fail('SIGN_IN_REQUIRED', 'Sign in to load your purchased licence.', 401);
    }
    $student = db_one('SELECT id, user_id FROM students WHERE mentor_id = ? AND user_id = ?', [$mid, $user['id']]);
    $device = request_device_id();
    $reference = clean_str(input('reference', ''), 40);
    ok(['activation' => $student ? student_licence_activation($mid, $student, $device, $reference) : null]);
}
$student = commerce_student($mentor);
$sid = (int) $student['id'];
if ($action === 'orders') {
    require_method('GET');
    $legacyFilter = $supportsUsd ? '' : ' AND amount_usd IS NULL';
    $rows = db_all('SELECT ' . SCAN_ORDER_FIELDS . ' FROM student_scan_orders
        WHERE mentor_id = ? AND student_id = ? AND order_kind = ?' . $legacyFilter . ' ORDER BY id DESC LIMIT 50', [$mid, $sid, $kind]);
    ok(['orders' => array_map('scan_order_format', $rows), 'balance' => student_balance($sid)]);
}
if ($action === 'create') {
    require_method('POST');
    $request = commerce_request_id(input('request_id'));
    if ($request === '' || !input_bool('accept_terms')) {
        fail('BAD_INPUT', 'Review the quote and accept the payment terms first.');
    }
    rate_limit_or_fail('scan_order', ['s' . $sid], 20, 3600, 'Too many purchase attempts. Please try again later.');
    $row = scan_checkout_create($mentor, $student, input_int('pack_id'), clean_str(input('method', ''), 20),
        clean_str(input('version', ''), 64), $request, $kind, request_device_id(), $currency);
    if (!$supportsUsd && $row['amount_usd'] !== null) {
        fail('APP_UPDATE_REQUIRED', 'Update MentorApp to view your existing USD purchase.', 409);
    }
    ok(['order' => scan_order_format($row, true)]);
}

if (!in_array($action, ['order', 'proof'], true)) {
    fail('BAD_INPUT', 'Unknown checkout action.');
}
$reference = clean_str(input('reference', ''), 40);
$order = scan_order_by_reference($mid, $sid, $reference);
if (!$order) {
    fail('NOT_FOUND', 'Purchase not found.', 404);
}
if (!$supportsUsd && $order['amount_usd'] !== null) {
    fail('APP_UPDATE_REQUIRED', 'Update MentorApp to view your USD purchase.', 409);
}
if ($action === 'proof') {
    require_method('POST');
    rate_limit_or_fail('scan_proof', ['s' . $sid], 12, 3600, 'Too many uploads. Please try again later.');
    try {
        $proof = mentor_eft_proof($_FILES['proof'] ?? []);
    } catch (DomainException $error) {
        fail('BAD_PROOF', $error->getMessage());
    }
    $request = input('request_id', '');
    if ($request !== '' && commerce_request_id($request) === '') {
        fail('BAD_INPUT', 'Select the proof again and try sending it.');
    }
    try {
        if (!scan_order_upload($mid, $sid, $reference, $proof, $request === '' ? null : $request)) {
            fail('ORDER_CLOSED', 'This purchase has already been approved.', 409);
        }
    } catch (DomainException $error) {
        fail('PROOF_NOT_SENT', $error->getMessage(), 409);
    }
    $order = scan_order_by_reference($mid, $sid, $reference);
} else {
    require_method('GET');
}
ok(['order' => scan_order_format($order, true), 'balance' => student_balance($sid)]);
