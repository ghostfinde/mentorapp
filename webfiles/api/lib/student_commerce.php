<?php
/** Mentor-collected scan checkout, scoped to the signed-in student and mentor. */

require_once __DIR__ . '/mentor_eft.php';
require_once __DIR__ . '/checkout_fx.php';

function student_commerce_installed(): bool
{
    static $ready = null;
    return $ready ??= (int) db_val(
        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()
         AND table_name IN ('mentor_scan_checkout','student_scan_orders','student_chat_messages')"
    ) === 3;
}

function commerce_student(array $mentor): array
{
    if (!auth_user()) {
        fail('SIGN_IN_REQUIRED', 'Sign in to use private messages and send payment proof.', 401);
    }
    return api_student($mentor);
}

function scan_checkout_config(int $mentorId): array
{
    $row = db_one('SELECT methods, terms FROM mentor_scan_checkout WHERE mentor_id = ?', [$mentorId]);
    $settings = json_decode($row['methods'] ?? '{}', true);
    $settings = is_array($settings) ? $settings : [];
    return [
        'methods' => $settings['published'] ?? $settings,
        'draft' => $settings['draft'] ?? null,
        'terms' => (string) ($row['terms'] ?? ''),
    ];
}

/** Keep the mentor's input when a method is switched off without exposing it to students. */
function scan_checkout_input(array $input): array
{
    $fields = [
        'bank' => array_fill_keys(array_keys(array_diff_key(MENTOR_EFT_FIELDS, ['whatsapp' => true])), 120),
        'payshap' => ['shap_id' => 80, 'bank_name' => 120, 'recipient' => 120, 'instructions' => 2000],
        'usdt' => ['wallet' => 128, 'network' => 60, 'rate' => 20],
        'link' => ['url' => 500, 'instructions' => 2000],
        'other' => ['label' => 50, 'instructions' => 2000],
        'link_usd' => ['url' => 500, 'instructions' => 2000],
        'other_usd' => ['label' => 50, 'instructions' => 2000],
    ];
    $form = [];
    foreach ($fields as $key => $limits) {
        $values = is_array($input[$key] ?? null) ? $input[$key] : [];
        $form[$key] = ['enabled' => !empty($values['enabled'])];
        foreach ($limits as $field => $limit) {
            $form[$key][$field] = clean_str($values[$field] ?? '', $limit);
        }
    }
    return $form;
}

/** Only complete, enabled payment options are made available. Details are rendered as plain text. */
function scan_checkout_methods(array $data): array
{
    $methods = [];
    $bank = is_array($data['bank'] ?? null) ? $data['bank'] : [];
    if (!empty($bank['enabled'])) {
        $details = [];
        foreach (array_diff_key(MENTOR_EFT_FIELDS, ['whatsapp' => true]) as $key => $label) {
            $details[$key] = clean_str($bank[$key] ?? '', 120);
        }
        if (!mentor_eft_bank_ready($details)) {
            throw new DomainException('Complete all five bank details before enabling bank transfer.');
        }
        $methods['bank'] = ['label' => 'Bank transfer', 'details' => $details];
    }
    $payshap = is_array($data['payshap'] ?? null) ? $data['payshap'] : [];
    if (!empty($payshap['enabled'])) {
        $shapId = clean_str($payshap['shap_id'] ?? '', 80);
        [$number, $bankSuffix] = array_pad(explode('@', $shapId, 2), 2, null);
        $number = preg_replace('/[ ()-]+/', '', $number);
        $number = preg_replace('/\A(?:\+27|27)(?=[1-9][0-9]{8}\z)/', '0', $number);
        if (!preg_match('/\A0[1-9][0-9]{8}\z/', $number)
            || ($bankSuffix !== null && !preg_match('/\A[A-Za-z0-9][A-Za-z0-9._-]{0,39}\z/', $bankSuffix))) {
            throw new DomainException('Enter a registered PayShap cellphone number or ShapID, for example 0821234567@bank.');
        }
        $bankName = clean_str($payshap['bank_name'] ?? '', 120);
        if ($bankName === '') {
            throw new DomainException('Enter the bank linked to your ShapID before enabling PayShap.');
        }
        $methods['payshap'] = [
            'label' => 'PayShap',
            'bank_name' => $bankName,
            'shap_id' => $number . ($bankSuffix !== null ? '@' . $bankSuffix : ''),
            'recipient' => clean_str($payshap['recipient'] ?? '', 120),
            'instructions' => clean_str($payshap['instructions'] ?? '', 2000),
        ];
    }
    $usdt = is_array($data['usdt'] ?? null) ? $data['usdt'] : [];
    if (!empty($usdt['enabled'])) {
        $wallet = clean_str($usdt['wallet'] ?? '', 128);
        $network = clean_str($usdt['network'] ?? '', 60);
        $rate = is_numeric($usdt['rate'] ?? null) ? (float) $usdt['rate'] : 0;
        if ($network === '' || !preg_match('/\A[A-Za-z0-9][A-Za-z0-9._:-]{7,127}\z/', $wallet)
            || !is_finite($rate) || $rate < 0.000001 || $rate > 100) {
            throw new DomainException('Enter a USDT network, wallet address and the amount of USDT per R1.');
        }
        $methods['usdt'] = ['label' => 'USDT', 'network' => $network, 'wallet' => $wallet, 'rate' => $rate];
    }
    foreach (['link' => 'ZAR', 'link_usd' => 'USD'] as $key => $currency) {
        $link = is_array($data[$key] ?? null) ? $data[$key] : [];
        if (empty($link['enabled'])) {
            continue;
        }
        $url = clean_str($link['url'] ?? '', 500);
        $parts = parse_url($url);
        if (!is_valid_url($url) || ($parts['scheme'] ?? '') !== 'https' || isset($parts['user']) || isset($parts['pass'])) {
            throw new DomainException('Enter a full HTTPS payment link for ' . $currency . '.');
        }
        $methods[$key] = [
            'label' => 'Payment link', 'url' => $url,
            'instructions' => clean_str($link['instructions'] ?? '', 2000), 'currency' => $currency,
        ];
    }
    foreach (['other' => 'ZAR', 'other_usd' => 'USD'] as $key => $currency) {
        $other = is_array($data[$key] ?? null) ? $data[$key] : [];
        if (empty($other['enabled'])) {
            continue;
        }
        $label = clean_str($other['label'] ?? '', 50);
        $instructions = clean_str($other['instructions'] ?? '', 2000);
        if ($label === '' || $instructions === '') {
            throw new DomainException('Name the ' . $currency . ' payment method and explain how students should pay.');
        }
        $methods[$key] = ['label' => $label, 'instructions' => $instructions, 'currency' => $currency];
    }
    return $methods;
}

function student_checkout_usd_price(string $price): ?string
{
    if ($price === '') {
        return null;
    }
    if (!preg_match('/\A[0-9]{1,8}(?:\.[0-9]{1,2})?\z/', $price)) {
        throw new DomainException('Enter a valid USD price with up to two decimal places.');
    }
    return (float) $price > 0 ? $price : null;
}

function scan_checkout_currency_methods(array $config, string $currency): array
{
    return array_filter($config['methods'], static fn(array $method): bool => ($method['currency'] ?? 'ZAR') === $currency);
}

function student_checkout_price(array $pack, string $currency): ?string
{
    if ($currency === 'ZAR' && (float) ($pack['price_usd'] ?? 0) > 0) {
        $rate = checkout_usd_zar_rate();
        $amount = $rate ? (float) $pack['price_usd'] * $rate['rate'] : 0;
    } else {
        $amount = (float) ($pack[$currency === 'USD' ? 'price_usd' : 'price_zar'] ?? 0);
    }
    $rounded = round($amount, 2);
    return $rounded >= 0.01 && $rounded <= 99999999.99 ? number_format($rounded, 2, '.', '') : null;
}

function scan_checkout_quote(array $pack, array $config, string $currency = 'ZAR'): array
{
    $priceKey = $currency === 'USD' ? 'price_usd' : 'price_zar';
    $price = student_checkout_price($pack, $currency);
    if ($price === null) {
        if ($currency === 'ZAR' && (float) ($pack['price_usd'] ?? 0) > 0) {
            fail('RAND_PRICE_UNAVAILABLE', 'Rand pricing is temporarily unavailable. Try again or choose USD when offered.', 503);
        }
        fail('ITEM_NOT_FOUND', 'That item is no longer available in the selected currency.', 404);
    }
    $methods = scan_checkout_currency_methods($config, $currency);
    $quote = [
        'order_kind' => $pack['order_kind'] ?? 'scan',
        'pack_id' => (int) $pack['id'],
        'pack_name' => $pack['name'],
        'scans' => (int) $pack['scans'],
        'currency' => $currency,
        $priceKey => $price,
        'terms' => $config['terms'],
        'methods' => [],
    ];
    foreach ($methods as $key => $method) {
        $quote['methods'][] = ['id' => $key, 'label' => $method['label']];
    }
    if ($currency === 'ZAR' && (float) ($pack['price_usd'] ?? 0) > 0) {
        $quote['base_price_usd'] = $pack['price_usd'];
        $quote['exchange_rate'] = checkout_usd_zar_rate();
    }
    // Requote if the selected price, destination, rate or terms changed.
    $quote['version'] = hash('sha256', json_encode([$quote, $methods], JSON_THROW_ON_ERROR));
    return $quote;
}

function scan_checkout_instructions(array $method, string $price): array
{
    if (isset($method['shap_id'])) {
        $steps = ['ShapID', $method['shap_id']];
        if (!empty($method['bank_name'])) {
            $steps[] = 'Bank';
            $steps[] = $method['bank_name'];
        }
        if ($method['recipient'] !== '') {
            $steps[] = 'Expected recipient';
            $steps[] = $method['recipient'];
        }
        $method['payshap_note'] = 'Choose PayShap in your banking app and confirm the recipient before sending the amount shown. Use the order reference if your bank offers a reference field.';
        if ($method['instructions'] !== '') {
            $method['payshap_note'] .= "\n\n" . $method['instructions'];
        }
        // Older app builds display the full details in their generic instructions card.
        $method['instructions'] = implode("\n", $steps) . "\n\n" . $method['payshap_note'];
    }
    if (isset($method['rate'])) {
        $method['amount_usdt'] = number_format((float) $price * (float) $method['rate'], 6, '.', '');
        unset($method['rate']);
    }
    if (isset($method['details'])) {
        foreach ($method['details'] as $key => $value) {
            $method['bank_details'][] = ['label' => MENTOR_EFT_FIELDS[$key], 'value' => $value];
        }
        unset($method['details']);
    }
    return $method;
}

const SCAN_ORDER_FIELDS = 'id, mentor_id, student_id, reference, pack_id, pack_name, scans, amount_zar, amount_usd, payment_method,
    accepted_terms, accepted_at, status, proof_mime, proof_version, proof_uploaded_at, review_note, reviewed_at, updated_at,
    order_kind, licence_id, purchase_device_id';

function scan_order_price_label(array $row): string
{
    return $row['amount_usd'] !== null ? 'US$' . $row['amount_usd'] : 'R' . $row['amount_zar'];
}

function scan_order_format(array $row, bool $full = false): array
{
    $usd = $row['amount_usd'] !== null;
    $result = [
        'reference' => $row['reference'],
        'order_kind' => $row['order_kind'],
        'pack_name' => $row['pack_name'],
        'scans' => (int) $row['scans'],
        'currency' => $usd ? 'USD' : 'ZAR',
        ($usd ? 'price_usd' : 'price_zar') => $usd ? $row['amount_usd'] : $row['amount_zar'],
        'status' => $row['status'],
        'has_proof' => $row['proof_uploaded_at'] !== null,
        'review_note' => $row['review_note'],
        'updated_at' => $row['updated_at'],
    ];
    if ($full) {
        $result['method'] = json_decode($row['payment_method'], true);
        $result['terms'] = $row['accepted_terms'];
    }
    return $result;
}

function scan_order_by_reference(int $mentorId, int $studentId, string $reference): ?array
{
    return db_one('SELECT ' . SCAN_ORDER_FIELDS . ' FROM student_scan_orders WHERE mentor_id = ? AND student_id = ? AND reference = ?',
        [$mentorId, $studentId, $reference]);
}

function commerce_request_id($raw): string
{
    return is_string($raw) && preg_match('/\A[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\z/', $raw)
        ? $raw : '';
}


/** Direct purchases are one-time licences. New stock and compatible paid legacy stock both work. */
function student_licence_products(array $mentor): array
{
    if (!(int) $mentor['mod_signals']) {
        return [];
    }
    $mid = (int) $mentor['id'];
    $balance = mentor_credits($mid)['licence'];
    $products = db_all('SELECT p.id, p.name, p.description, p.price, p.price_usd,
        EXISTS (SELECT 1 FROM licenses l WHERE l.mentor_id = p.mentor_id AND l.product_id = p.id
          AND COALESCE(l.subscription_required, p.requires_subscription) = 0 AND ' . LICENCE_UNASSIGNED_STOCK . ') AS old_stock
        FROM products p WHERE p.mentor_id = ? AND p.active = 1 AND (p.price > 0 OR p.price_usd > 0) ORDER BY p.name', [$mid]);
    return array_map(static function (array $product) use ($balance): array {
        return [
            'id' => (int) $product['id'], 'name' => $product['name'], 'description' => $product['description'],
            'scans' => 0, 'price_zar' => $product['price'], 'price_usd' => $product['price_usd'], 'order_kind' => 'licence',
            'in_stock' => $balance > 0 || (bool) $product['old_stock'],
        ];
    }, $products);
}

function student_checkout_item(array $mentor, int $id, string $kind): ?array
{
    if ($kind === 'licence') {
        foreach (student_licence_products($mentor) as $product) {
            if ($product['id'] === $id) return $product;
        }
        return null;
    }
    return db_one('SELECT id, name, scans, price_zar, price_usd FROM scan_packs WHERE id = ? AND mentor_id = ? AND active = 1',
        [$id, $mentor['id']]);
}

function student_licence_activation(int $mid, array $student, string $device, string $reference): ?array
{
    if (!valid_device_id($device)) {
        return null;
    }
    $order = db_one("SELECT o.reference, l.license_key FROM student_scan_orders o
        JOIN licenses l ON l.id = o.licence_id AND l.mentor_id = o.mentor_id AND l.user_id = ?
        JOIN license_devices d ON d.id = (SELECT MIN(ld.id) FROM license_devices ld WHERE ld.license_id = l.id)
        JOIN products p ON p.id = l.product_id AND p.active = 1
        WHERE o.mentor_id = ? AND o.student_id = ? AND o.order_kind = 'licence' AND o.status = 'approved'
          AND BINARY o.purchase_device_id = ? AND BINARY d.device_id = ? AND l.status = 'active'
          AND (l.expires_at IS NULL OR l.expires_at >= CURRENT_DATE) AND (? = '' OR o.reference = ?)
        ORDER BY o.reviewed_at DESC, o.id DESC LIMIT 1", [$student['user_id'], $mid, $student['id'], $device, $device, $reference, $reference]);
    return $order;
}

function scan_checkout_create(array $mentor, array $student, int $packId, string $methodId, string $version, string $requestId,
    string $kind = 'scan', string $device = '', string $currency = 'ZAR'): array
{
    $mid = (int) $mentor['id'];
    $sid = (int) $student['id'];
    $existing = db_one('SELECT ' . SCAN_ORDER_FIELDS . ' FROM student_scan_orders WHERE mentor_id = ? AND student_id = ? AND request_id = ?',
        [$mid, $sid, $requestId]);
    if ($existing) {
        return $existing;
    }
    if ($kind === 'licence' && !valid_device_id($device)) {
        fail('DEVICE_REQUIRED', 'Use the app on the device where you want to activate this licence.');
    }
    if ($kind === 'licence') {
        $pending = db_one("SELECT " . SCAN_ORDER_FIELDS . " FROM student_scan_orders
            WHERE mentor_id = ? AND student_id = ? AND order_kind = 'licence' AND pack_id = ? AND BINARY purchase_device_id = ?
              AND status IN ('awaiting_proof','review','changes_requested') ORDER BY id DESC LIMIT 1", [$mid, $sid, $packId, $device]);
        if ($pending) return $pending;
    }
    $pack = student_checkout_item($mentor, $packId, $kind);
    $config = scan_checkout_config($mid);
    $usd = $currency === 'USD';
    $priceKey = $usd ? 'price_usd' : 'price_zar';
    $methods = scan_checkout_currency_methods($config, $currency);
    if (!$pack || ($kind === 'scan' && (int) $pack['scans'] < 1) || !isset($methods[$methodId])) {
        fail('ITEM_NOT_FOUND', 'That item or payment method is no longer available.', 404);
    }
    if ($kind === 'licence' && !$pack['in_stock']) {
        fail('LICENCE_UNAVAILABLE', 'Your mentor has no licence stock for this robot. Contact them before paying.', 409);
    }
    $quote = scan_checkout_quote($pack, $config, $currency);
    if (!hash_equals($quote['version'], $version)) {
        fail('CHECKOUT_CHANGED', 'The price, payment details or terms changed. Review the updated checkout.', 409);
    }
    if (mentor_credits($mid)['scan'] < $quote['scans']) {
        fail('PACK_UNAVAILABLE', 'Your mentor needs to restock this pack. Contact them before paying.', 409);
    }
    $reference = ($kind === 'licence' ? 'LIC-' : 'SCAN-') . strtoupper(random_hex(8));
    $amount = $quote[$priceKey];
    $method = scan_checkout_instructions($methods[$methodId], $amount);
    db_exec(
        'INSERT INTO student_scan_orders (mentor_id, student_id, reference, request_id, pack_id, pack_name, scans, amount_zar, amount_usd,
         payment_method, accepted_terms, accepted_at, updated_at, order_kind, purchase_device_id)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON DUPLICATE KEY UPDATE id = id',
        [$mid, $sid, $reference, $requestId, $packId, $pack['name'], $quote['scans'], $usd ? '0.00' : $amount,
            $usd ? $amount : null, json_encode($method, JSON_THROW_ON_ERROR), $config['terms'], now(), now(),
            $kind, $kind === 'licence' ? $device : null]
    );
    return db_one('SELECT ' . SCAN_ORDER_FIELDS . ' FROM student_scan_orders WHERE mentor_id = ? AND student_id = ? AND request_id = ?',
        [$mid, $sid, $requestId]) ?? throw new RuntimeException('Could not recover the created order.');
}

/** Store the proof and optional chat entry atomically. Notify when it first needs review. */
function scan_order_upload(int $mid, int $sid, string $reference, array $proof, ?string $requestId = null): bool
{
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $order = db_one('SELECT id, reference, pack_name, amount_zar, amount_usd, status, order_kind FROM student_scan_orders
            WHERE mentor_id = ? AND student_id = ? AND reference = ? FOR UPDATE', [$mid, $sid, $reference]);
        if (!$order) {
            $pdo->rollBack();
            return false;
        }
        if ($requestId !== null) {
            $added = db_exec("INSERT INTO student_chat_messages (mentor_id, student_id, sender, request_id, scan_order_id, body, created_at)
                VALUES (?, ?, 'student', ?, ?, ?, ?) ON DUPLICATE KEY UPDATE id = id",
                [$mid, $sid, $requestId, $order['id'], 'Payment proof sent', now()]);
            if ($added === 0) {
                $message = db_one("SELECT scan_order_id FROM student_chat_messages
                    WHERE mentor_id = ? AND student_id = ? AND sender = 'student' AND request_id = ? FOR UPDATE",
                    [$mid, $sid, $requestId]);
                if ((int) ($message['scan_order_id'] ?? 0) !== (int) $order['id']) {
                    throw new DomainException('This upload request belongs to a different message. Select the file again.');
                }
                $pdo->commit();
                return true;
            }
        }
        if (!in_array($order['status'], ['awaiting_proof', 'review', 'changes_requested'], true)) {
            $pdo->rollBack();
            return false;
        }
        db_exec("UPDATE student_scan_orders SET proof_mime = ?, proof_data = ?, proof_version = proof_version + 1,
            proof_uploaded_at = ?, status = 'review', review_note = NULL, reviewed_by = NULL, reviewed_at = NULL, updated_at = ?
            WHERE id = ?", [$proof[0], $proof[1], now(), now(), $order['id']]);
        $pdo->commit();
    } catch (Throwable $error) {
        $pdo->rollBack();
        throw $error;
    }
    if ($order['status'] !== 'review') {
        scan_order_notify_proof($mid, $order);
    }
    return true;
}

function scan_order_notify_proof(int $mentorId, array $order): void
{
    $orderId = (int) $order['id'];
    try {
        $mentorEmail = db_val("SELECT email FROM admins
            WHERE mentor_id = ? AND role = 'mentor' AND status = 'active' ORDER BY id LIMIT 1", [$mentorId]);
        if (!filter_var($mentorEmail, FILTER_VALIDATE_EMAIL) || !filter_var(MAIL_FROM, FILTER_VALIDATE_EMAIL)) {
            error_log('Scan pack proof email address unavailable for order ' . $orderId);
            return;
        }
        $isLicence = $order['order_kind'] === 'licence';
        $subject = $isLicence ? 'MentorApp licence payment ready for review' : 'MentorApp scan pack payment ready for review';
        $body = "A student submitted payment proof.\n\n"
            . $order['pack_name'] . ' (' . scan_order_price_label($order) . ")\n"
            . "Payment reference " . $order['reference'] . "\n\n"
            . ($isLicence ? "Sign in to verify the payment and activate the student’s licence.\n"
                : "Sign in to verify the payment and approve the scan allocation.\n")
            . site_url('admin/login.php?review_purchase=' . $orderId);
        if (!@mail($mentorEmail, $subject, $body, 'From: ' . MAIL_FROM)) {
            error_log('Scan pack proof email could not be submitted for order ' . $orderId);
        }
    } catch (Throwable $error) {
        error_log('Scan pack proof email failed for order ' . $orderId);
    }
}

/** Locks the exact proof version reviewed and transfers the credits once. */
function scan_order_review(int $mid, int $orderId, int $proofVersion, int $adminId, bool $approve, string $note): void
{
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $order = db_one('SELECT ' . SCAN_ORDER_FIELDS . ' FROM student_scan_orders WHERE mentor_id = ? AND id = ? FOR UPDATE',
            [$mid, $orderId]);
        if (!$order || $order['status'] !== 'review' || (int) $order['proof_version'] !== $proofVersion
            || $order['proof_uploaded_at'] === null) {
            throw new DomainException('This proof changed or has already been reviewed. Reload the purchase.');
        }
        $status = 'changes_requested';
        $licenceId = null;
        if ($approve) {
            $student = db_one('SELECT s.id, s.mentor_id, u.id AS user_id, u.name, u.email
                FROM students s JOIN users u ON u.id = s.user_id AND u.status = \'active\'
                WHERE s.id = ? AND s.mentor_id = ?',
                [$order['student_id'], $mid]);
            $scans = (int) $order['scans'];
            if (!$student) {
                throw new DomainException('The student account is no longer available.');
            }
            if ($order['order_kind'] === 'licence') {
                $device = (string) $order['purchase_device_id'];
                if (!valid_device_id($device)) {
                    throw new DomainException('The purchase device is missing. Ask the student to contact support.');
                }
                $mentor = find_mentor($mid);
                if (!$mentor || !(int) $mentor['mod_signals']) {
                    throw new DomainException('Enable signals before approving a robot licence.');
                }
                $licenceId = licence_issue_one($mentor, (int) $order['pack_id'], false, null,
                    ['name' => $student['name'], 'email' => $student['email'], 'user_id' => $student['user_id'], 'note' => $order['reference']],
                    substr(hash('sha256', 'licence-order:' . $order['reference']), 0, 32), $adminId);
                db_exec('INSERT INTO license_devices (license_id, device_id, first_seen, last_seen) VALUES (?, ?, ?, ?)',
                    [$licenceId, $device, now(), now()]);
            } else {
                if ($scans < 1) {
                    throw new DomainException('The scan allocation is no longer available.');
                }
                if (!mentor_credit_change($mid, 'scan', -$scans, 'student_purchase', $order['reference'], $order['pack_name'], $adminId)) {
                    throw new DomainException('Your scan pool is too low to approve this payment. Top up in Billing & credits.');
                }
                student_credit($student, $scans, 'purchase', $order['reference'], $order['pack_name'], $adminId);
            }
            $status = 'approved';
        }
        db_exec('UPDATE student_scan_orders SET status = ?, review_note = ?, reviewed_by = ?, reviewed_at = ?, updated_at = ?, licence_id = ? WHERE id = ?',
            [$status, $note !== '' ? $note : null, $adminId, now(), now(), $licenceId, $orderId]);
        $pdo->commit();
    } catch (Throwable $error) {
        $pdo->rollBack();
        throw $error;
    }
}

function student_chat_read(int $mid, int $sid, string $reader, int $before = 0): array
{
    $params = [$mid, $sid];
    $older = $before > 0 ? ' AND m.id < ?' : '';
    if ($older !== '') {
        $params[] = $before;
    }
    $rows = db_all('SELECT m.id, m.sender, m.body, m.created_at, o.id AS purchase_id, o.reference AS purchase_reference
        FROM student_chat_messages m LEFT JOIN student_scan_orders o
          ON o.id = m.scan_order_id AND o.mentor_id = m.mentor_id AND o.student_id = m.student_id
        WHERE m.mentor_id = ? AND m.student_id = ?' . $older . ' ORDER BY m.id DESC LIMIT 61', $params);
    $messages = array_slice($rows, 0, 60);
    if ($messages && $before === 0) {
        db_exec('UPDATE student_chat_messages SET read_at = ? WHERE mentor_id = ? AND student_id = ?
            AND sender <> ? AND id <= ? AND read_at IS NULL', [now(), $mid, $sid, $reader, $messages[0]['id']]);
    }
    return ['messages' => array_reverse($messages), 'has_older' => count($rows) > count($messages)];
}

function student_chat_send(int $mid, int $sid, string $sender, string $message, ?string $requestId = null): void
{
    db_exec('INSERT INTO student_chat_messages (mentor_id, student_id, sender, request_id, body, created_at)
        VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE id = id', [$mid, $sid, $sender, $requestId, $message, now()]);
}
