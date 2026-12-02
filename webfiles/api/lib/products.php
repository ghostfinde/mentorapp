<?php
/** Signal products for the legacy trading_api.php / signals.php endpoints. */

/** The mentor named by X-Mentor-Code (if the app sent one), else null. Legacy calls scope to it when present. */
function legacy_mentor_scope(): ?int
{
    $code = normalise_mentor_code(request_header('X-Mentor-Code') ?? '');
    if ($code === '') {
        return null;
    }
    $m = find_mentor_by_code($code);
    return $m ? (int) $m['id'] : null;
}

function product_find_by_api_code(string $apiCode, ?int $mentorId): ?array
{
    $sql = 'SELECT * FROM products WHERE api_code = ? AND active = 1';
    $params = [trim($apiCode)];
    if ($mentorId !== null) {
        $sql .= ' AND mentor_id = ?';
        $params[] = $mentorId;
    }
    return db_one($sql, $params);
}

function product_find_by_id(int $id, ?int $mentorId): ?array
{
    $sql = 'SELECT * FROM products WHERE id = ? AND active = 1';
    $params = [$id];
    if ($mentorId !== null) {
        $sql .= ' AND mentor_id = ?';
        $params[] = $mentorId;
    }
    return db_one($sql, $params);
}

/** ProductDetails JSON (Kotlin api/ApiService.kt). */
function product_details_json(array $p): array
{
    return [
        'success' => true,
        'product_id' => (int) $p['id'],
        'product_name' => $p['name'],
        'product_description' => $p['description'],
        'product_image' => upload_url($p['image_path']),
        'product_logo' => upload_url($p['logo_path']),
        'platform' => $p['platform'],
        'price' => (float) $p['price'],
        'api_code' => $p['api_code'],
    ];
}

/** ProductImagesResponse JSON. */
function product_images_json(array $p): array
{
    return [
        'success' => true,
        'product_id' => (int) $p['id'],
        'product_name' => $p['name'],
        'product_description' => $p['description'],
        'main_image' => upload_url($p['image_path']),
        'logo' => upload_url($p['logo_path']),
        'platform' => $p['platform'],
        'price' => (float) $p['price'],
        'api_code' => $p['api_code'],
    ];
}

/** Symbols for a product; a sensible default list when the mentor configured none. */
function product_symbols_json(int $productId): array
{
    $rows = db_all('SELECT name, description, min_lot, max_lot FROM product_symbols WHERE product_id = ? ORDER BY name', [$productId]);
    if (!$rows) {
        $rows = [
            ['name' => 'XAUUSD', 'description' => 'Gold vs US Dollar', 'min_lot' => 0.01, 'max_lot' => 50],
            ['name' => 'EURUSD', 'description' => 'Euro vs US Dollar', 'min_lot' => 0.01, 'max_lot' => 100],
            ['name' => 'GBPUSD', 'description' => 'British Pound vs US Dollar', 'min_lot' => 0.01, 'max_lot' => 100],
            ['name' => 'USDJPY', 'description' => 'US Dollar vs Japanese Yen', 'min_lot' => 0.01, 'max_lot' => 100],
            ['name' => 'US30', 'description' => 'Dow Jones 30', 'min_lot' => 0.01, 'max_lot' => 50],
            ['name' => 'NAS100', 'description' => 'Nasdaq 100', 'min_lot' => 0.01, 'max_lot' => 50],
            ['name' => 'BTCUSD', 'description' => 'Bitcoin vs US Dollar', 'min_lot' => 0.01, 'max_lot' => 10],
        ];
    }
    $out = [];
    foreach ($rows as $r) {
        $out[] = [
            'name' => $r['name'],
            'description' => $r['description'],
            'min_lot' => (float) $r['min_lot'],
            'max_lot' => (float) $r['max_lot'],
        ];
    }
    return $out;
}

/**
 * Signal JSON (non-null tp/sl/comment because the Kotlin model declares them non-null).
 * The app only accepts signals whose comment equals the product name (SignalListener.isSignalAllowed),
 * so "comment" is always the product name; the mentor's own note is sent as "note".
 * lots: the mentor's volume, or the product's default_lots when the product is in 'student' lots mode
 * (the app's own per-symbol lot settings then apply).
 */
function signal_json(array $s, array $product): array
{
    $lots = ($product['lots_mode'] ?? 'mentor') === 'student' ? (float) $product['default_lots'] : (float) $s['lots'];
    return [
        'id' => (int) $s['id'],
        'ticket' => (int) $s['ticket'],
        'symbol' => $s['symbol'],
        'type' => $s['type'] === 'BUY' ? 'BUY' : 'SELL',
        'price' => (float) $s['price'],
        'tp' => $s['tp'] !== null ? (float) $s['tp'] : 0.0,
        'sl' => $s['sl'] !== null ? (float) $s['sl'] : 0.0,
        'lots' => $lots > 0 ? $lots : 0.01,
        'comment' => $product['name'],
        'note' => (string) $s['comment'],
        'source' => $s['source'] ?? 'portal',
        'created_at' => $s['created_at'],
        'updated_at' => $s['updated_at'],
    ];
}
