<?php
/**
 * MT5 trade copier: mentor's terminal (MentorApp_TradeCopier.mq5) → api/copier/push.php → signals.
 *
 * The app only executes MARKET orders and treats anything that is not exactly "BUY" as SELL, so:
 *  - market BUY/SELL "open" events become signals with status 'open' (published by signals.php);
 *  - pending orders are stored with status 'pending' (never published); when the copier later reports the
 *    filled position (an "open" event with the same ticket) the row becomes a market BUY/SELL with status 'open';
 *  - modify/close events only update the stored signal (informational — the app does not close trades).
 */

const COPIER_MARKET_TYPES = ['BUY', 'SELL'];
const COPIER_PENDING_TYPES = ['BUY_LIMIT', 'SELL_LIMIT', 'BUY_STOP', 'SELL_STOP', 'BUY_STOP_LIMIT', 'SELL_STOP_LIMIT'];

function copier_token_new(): string
{
    return 'mac_' . random_hex(20);
}

/** Authenticates the EA. Returns ['token' => row, 'mentor' => row] or fails 401. */
function copier_auth(): array
{
    $t = request_header('X-Copier-Token');
    if (!$t) {
        $h = request_header('Authorization');
        if ($h && preg_match('/^Bearer\s+(\S+)$/i', trim($h), $m)) {
            $t = $m[1];
        }
    }
    if (!$t) {
        $t = (string) input('token', '');
    }
    $t = trim((string) $t);
    if (!preg_match('/^mac_[a-f0-9]{40}$/', $t)) {
        fail('COPIER_TOKEN_INVALID', 'Copier token missing or malformed. Paste the token from the dashboard (MT5 Copier page).', 401);
    }
    $tok = db_one("SELECT * FROM copier_tokens WHERE token_hash = ? AND status = 'active'", [hash('sha256', $t)]);
    if (!$tok) {
        fail('COPIER_TOKEN_INVALID', 'This copier token was revoked or does not exist.', 401);
    }
    $mentor = find_mentor((int) $tok['mentor_id']);
    if (!$mentor || $mentor['status'] !== 'active') {
        fail('MENTOR_INACTIVE', 'This mentor account is not active.', 403);
    }
    if (!rate_limit_hit('copier', 't' . $tok['id'], 600, 60)) {
        fail('RATE_LIMITED', 'Too many copier requests.', 429);
    }
    return ['token' => $tok, 'mentor' => $mentor];
}

/** Target product: explicit api code (must be the mentor's) → token's product → mentor default → first active product. */
function copier_product(array $mentor, array $tok, string $apiCode): ?array
{
    $mid = (int) $mentor['id'];
    if ($apiCode !== '') {
        return db_one('SELECT * FROM products WHERE api_code = ? AND mentor_id = ? AND active = 1', [$apiCode, $mid]);
    }
    foreach ([$tok['product_id'], $mentor['default_product_id']] as $pid) {
        if ($pid) {
            $p = db_one('SELECT * FROM products WHERE id = ? AND mentor_id = ? AND active = 1', [$pid, $mid]);
            if ($p) {
                return $p;
            }
        }
    }
    return db_one('SELECT * FROM products WHERE mentor_id = ? AND active = 1 ORDER BY id LIMIT 1', [$mid]);
}

function copier_num($v): ?float
{
    return is_numeric($v) ? (float) $v : null;
}

/** Handles one event from the EA. Returns ['ticket', 'event', 'status', 'signal_id', 'message']. */
function copier_handle_event(array $mentor, array $tok, array $product, array $ev): array
{
    $mid = (int) $mentor['id'];
    $tid = (int) $tok['id'];
    $event = strtolower(clean_str($ev['event'] ?? '', 10));
    $ticket = isset($ev['ticket']) && is_numeric($ev['ticket']) ? (string) (int) $ev['ticket'] : '0';
    $symbol = strtoupper(preg_replace('/[^A-Za-z0-9._#-]/', '', clean_str($ev['symbol'] ?? '', 40)));
    $type = strtoupper(preg_replace('/[^A-Za-z_]/', '', clean_str($ev['type'] ?? '', 20)));
    $volume = copier_num($ev['volume'] ?? null);
    $price = copier_num($ev['price'] ?? null);
    $sl = copier_num($ev['sl'] ?? null);
    $tp = copier_num($ev['tp'] ?? null);
    $sl = ($sl !== null && $sl > 0) ? $sl : null;
    $tp = ($tp !== null && $tp > 0) ? $tp : null;
    $comment = clean_str($ev['comment'] ?? '', 160);
    $age = isset($ev['age_seconds']) && is_numeric($ev['age_seconds']) ? (int) $ev['age_seconds'] : 0;

    $result = function (string $status, ?int $signalId, string $message) use ($mid, $tid, $event, $ticket, $symbol, $type, $volume, $price, $sl, $tp, $comment): array {
        db_exec(
            'INSERT INTO copier_events (mentor_id, token_id, signal_id, event, ticket, symbol, type, volume, price, sl, tp, comment, result, message, created_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)',
            [$mid, $tid, $signalId, $event !== '' ? $event : '?', $ticket, $symbol ?: null, $type ?: null, $volume, $price, $sl, $tp, $comment ?: null, $status, substr($message, 0, 255), now()]
        );
        return ['ticket' => $ticket, 'event' => $event, 'status' => $status, 'signal_id' => $signalId, 'message' => $message];
    };

    if ($ticket === '0' || !in_array($event, ['open', 'modify', 'close'], true)) {
        return $result('error', null, 'Event needs a ticket and event open|modify|close.');
    }
    $existing = db_one('SELECT * FROM signals WHERE copier_token_id = ? AND mt5_ticket = ?', [$tid, $ticket]);

    if ($event === 'open') {
        $isMarket = in_array($type, COPIER_MARKET_TYPES, true);
        $isPending = in_array($type, COPIER_PENDING_TYPES, true);
        if (!$isMarket && !$isPending) {
            return $result('error', null, 'Unknown order type ' . $type);
        }
        if ($symbol === '' || $price === null || $price <= 0 || $volume === null || $volume <= 0) {
            return $result('error', null, 'open needs symbol, price > 0 and volume > 0.');
        }
        $side = strpos($type, 'BUY') === 0 ? 'BUY' : 'SELL';
        $staleMin = max(1, (int) setting_get('copier_stale_minutes', '10'));

        if ($existing) {
            if ($existing['status'] === 'pending' && $isMarket) {
                // Pending order filled: publish now as a market order (never published before, so the app sees it as new).
                db_exec("UPDATE signals SET status = 'open', type = ?, symbol = ?, price = ?, sl = ?, tp = ?, lots = ?, created_at = ?, updated_at = ? WHERE id = ?",
                    [$side, $symbol, $price, $sl, $tp, round($volume, 2), now(), now(), $existing['id']]);
                return $result('filled', (int) $existing['id'], 'Pending order filled - published as market ' . $side);
            }
            return $result('duplicate', (int) $existing['id'], 'Already received');
        }
        $status = $isPending ? 'pending' : 'open';
        $msg = $isPending ? 'Pending order stored; published when it fills' : 'Published to ' . $product['name'];
        if ($isMarket && $age > $staleMin * 60) {
            $status = 'ignored';
            $msg = 'Not published: position is ' . round($age / 60) . ' min old (limit ' . $staleMin . ' min)';
        }
        $n = db_exec(
            'INSERT IGNORE INTO signals (mentor_id, product_id, ticket, symbol, type, price, sl, tp, lots, comment, source, status, order_type, copier_token_id, mt5_ticket, created_at, updated_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)',
            [$mid, $product['id'], $ticket, $symbol, $side, $price, $sl, $tp, round($volume, 2), $comment ?: null, 'copier', $status, $type, $tid, $ticket, now(), now()]
        );
        $sid = $n === 1 ? db_insert_id() : (int) db_val('SELECT id FROM signals WHERE copier_token_id = ? AND mt5_ticket = ?', [$tid, $ticket]);
        return $result($n === 1 ? ($status === 'open' ? 'published' : $status) : 'duplicate', $sid ?: null, $msg);
    }

    if (!$existing) {
        return $result('unknown', null, 'No signal for this ticket (opened before the copier was running?)');
    }
    $sid = (int) $existing['id'];

    if ($event === 'modify') {
        $sets = 'sl = ?, tp = ?, updated_at = ?';
        $params = [$sl, $tp, now()];
        if ($existing['status'] === 'pending' && $price !== null && $price > 0) {
            $sets .= ', price = ?';
            $params[] = $price;
        }
        $params[] = $sid;
        db_exec("UPDATE signals SET $sets WHERE id = ?", $params);
        return $result('updated', $sid, 'SL/TP updated (informational)');
    }

    // close
    if ($existing['status'] === 'pending') {
        db_exec("UPDATE signals SET status = 'cancelled', closed_at = ?, updated_at = ? WHERE id = ?", [now(), now(), $sid]);
        return $result('cancelled', $sid, 'Pending order removed');
    }
    if ($existing['status'] === 'closed') {
        return $result('duplicate', $sid, 'Already closed');
    }
    db_exec("UPDATE signals SET status = IF(status = 'ignored', 'ignored', 'closed'), closed_price = ?, closed_at = ?, updated_at = ? WHERE id = ?",
        [$price !== null && $price > 0 ? $price : null, now(), now(), $sid]);
    return $result('closed', $sid, 'Marked closed (informational; students close their own trades)');
}
