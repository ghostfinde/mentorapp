<?php
/**
 * Mentor credits bought from the platform:
 *  - licence_credits: one is consumed per licence key a mentor issues.
 *  - scan_credits:    the mentor's scan pool. Redeem codes and free scans for new students are paid from it.
 * Every change goes through mentor_credit_change() and is written to mentor_credit_ledger.
 */

const CREDIT_COLUMNS = ['licence' => 'licence_credits', 'scan' => 'scan_credits'];

/**
 * Atomically adds $delta (may be negative) to a mentor's pool. A negative change is refused (returns false)
 * when the pool would go below zero, unless $allowNegative. Returns true on success.
 */
function mentor_credit_change(int $mentorId, string $kind, int $delta, string $reason, ?string $ref = null, ?string $note = null, ?int $adminId = null, bool $allowNegative = false): bool
{
    if (!array_key_exists($kind, CREDIT_COLUMNS)) {
        throw new InvalidArgumentException('Unknown credit kind');
    }
    if ($delta === 0) {
        return true;
    }
    $col = CREDIT_COLUMNS[$kind];
    if ($delta < 0 && !$allowNegative) {
        $n = db_exec("UPDATE mentors SET $col = $col + ? WHERE id = ? AND $col >= ?", [$delta, $mentorId, -$delta]);
    } else {
        $n = db_exec("UPDATE mentors SET $col = $col + ? WHERE id = ?", [$delta, $mentorId]);
    }
    if ($n !== 1) {
        return false;
    }
    $after = (int) db_val("SELECT $col FROM mentors WHERE id = ?", [$mentorId]);
    db_exec(
        'INSERT INTO mentor_credit_ledger (mentor_id, kind, delta, balance_after, reason, ref, note, admin_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)',
        [$mentorId, $kind, $delta, $after, substr($reason, 0, 30), $ref !== null ? substr($ref, 0, 64) : null, $note !== null ? substr($note, 0, 255) : null, $adminId, now()]
    );
    return true;
}

function mentor_credits(int $mentorId): array
{
    $r = db_one('SELECT licence_credits, scan_credits FROM mentors WHERE id = ?', [$mentorId]);
    return ['licence' => (int) ($r['licence_credits'] ?? 0), 'scan' => (int) ($r['scan_credits'] ?? 0)];
}

// ─── Platform prices (editable by the super admin in Platform settings) ─────

function licence_price(): float
{
    $v = (float) setting_get('licence_price', '150');
    return $v >= 5 ? round($v, 2) : 150.0;
}

const SCAN_BUNDLE_STARTER_SCANS = 150;
const SCAN_BUNDLE_STARTER_CENTS = 15000;
const SCAN_BUNDLE_MAX_CENTS = 250000;
const DEFAULT_SCAN_BUNDLES = "1000=700\n4000=2500";

/** Configured bundles extend the fixed starter with increasing totals and lower rates per scan. */
function scan_bundle_tiers(string $raw): ?array
{
    $starter = SCAN_BUNDLE_STARTER_SCANS;
    $tiers = [$starter => ['scans' => $starter, 'cents' => SCAN_BUNDLE_STARTER_CENTS]];
    foreach (preg_split('/[\r\n;]+/', $raw) as $line) {
        if (trim($line) === '') {
            continue;
        }
        if (!preg_match('/^\s*(\d+)\s*=\s*(\d+(?:\.\d{1,2})?)\s*$/', $line, $match)) {
            return null;
        }
        $scans = (int) $match[1];
        $cents = (int) round((float) $match[2] * 100);
        if ($scans === $starter && $cents === SCAN_BUNDLE_STARTER_CENTS) {
            continue;
        }
        if ($scans <= $starter || $scans > 2147483647 || $cents <= SCAN_BUNDLE_STARTER_CENTS
            || $cents > SCAN_BUNDLE_MAX_CENTS || isset($tiers[$scans])) {
            return null;
        }
        $tiers[$scans] = ['scans' => $scans, 'cents' => $cents];
    }
    ksort($tiers);
    $last = null;
    foreach ($tiers as $tier) {
        if ($last && ($tier['cents'] <= $last['cents'] || $tier['cents'] * $last['scans'] >= $last['cents'] * $tier['scans'])) {
            return null;
        }
        $last = $tier;
    }
    return $tiers;
}

/** Returns the current mentor bundles, keyed by scan quantity. */
function scan_bundles(): array
{
    return scan_bundle_tiers(setting_get('scan_bundles', DEFAULT_SCAN_BUNDLES)) ?? scan_bundle_tiers(DEFAULT_SCAN_BUNDLES);
}

/** Exact checkout price in cents, interpolated between tiers, or null if support should quote it. */
function scan_bundle_quote(int $scans, array $tiers): ?int
{
    if ($scans < SCAN_BUNDLE_STARTER_SCANS || $scans > 2147483647) {
        return null;
    }
    $next = ['scans' => 0, 'cents' => 0];
    foreach ($tiers as $tier) {
        $previous = $next;
        $next = $tier;
        if ($scans <= $next['scans']) {
            break;
        }
    }
    $width = $next['scans'] - $previous['scans'];
    $rise = $next['cents'] - $previous['cents'];
    $cents = $previous['cents'] + intdiv(($scans - $previous['scans']) * $rise + intdiv($width, 2), $width);
    return $cents <= SCAN_BUNDLE_MAX_CENTS ? $cents : null;
}

// ─── Licence keys ────────────────────────────────────────────────────────────

/** A new random key in the platform format: CODE-XXXX-XXXX-XXXX. */
function licence_key_new(string $mentorCode): string
{
    return $mentorCode . '-' . random_code(4) . '-' . random_code(4) . '-' . random_code(4);
}

/**
 * Inserts up to $count unassigned keys for a product. Returns the created keys.
 * Does NOT touch credits — callers consume credits first.
 */
function licences_generate(array $mentor, int $productId, int $count, ?string $expiresAt, string $source, ?string $purchaseRef = null, array $owner = []): array
{
    $made = [];
    for ($i = 0; $i < $count; $i++) {
        for ($try = 0; $try < 6; $try++) {
            $key = ($count === 1 && !empty($owner['custom_key'])) ? $owner['custom_key'] : licence_key_new($mentor['code']);
            $n = db_exec(
                'INSERT IGNORE INTO licenses (mentor_id, product_id, license_key, user_name, user_email, user_id, expires_at, device_limit, status, note, source, purchase_ref, purchased_at, created_at)
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)',
                [$mentor['id'], $productId, $key, $owner['name'] ?? null, $owner['email'] ?? null, $owner['user_id'] ?? null, $expiresAt,
                 1, 'active', $owner['note'] ?? null, $source, $purchaseRef, $purchaseRef !== null ? now() : null, now()]
            );
            if ($n === 1) {
                $made[] = $key;
                break;
            }
            if (!empty($owner['custom_key'])) {
                break; // custom key taken
            }
        }
    }
    return $made;
}

// ─── Mentor purchases (PayFast, platform merchant) ──────────────────────────

function mentor_purchase_reference(int $mentorId, string $prefix = 'MP'): string
{
    for ($i = 0; $i < 5; $i++) {
        $ref = $prefix . '-' . $mentorId . '-' . random_code(8);
        if (!db_val('SELECT id FROM mentor_purchases WHERE reference = ?', [$ref])) {
            return $ref;
        }
    }
    return $prefix . '-' . $mentorId . '-' . strtoupper(random_hex(6));
}

/** Applies a paid purchase within the caller's transaction. */
function mentor_purchase_apply_credits(array $p, array $mentor, ?int $reviewerId = null): void
{
    $mid = (int) $mentor['id'];
    if ($p['kind'] === 'licences') {
        $qty = (int) $p['quantity'];
        mentor_credit_change($mid, 'licence', $qty, 'purchase', $p['reference'], $qty . ' licence keys bought', $reviewerId);
        $product = db_one('SELECT * FROM products WHERE id = ? AND mentor_id = ?', [$p['product_id'], $mid]);
        if ($product) {
            $days = $p['expiry_days'] !== null ? (int) $p['expiry_days'] : (int) $product['default_expiry_days'];
            $expires = $days > 0 ? date('Y-m-d', time() + $days * 86400) : null;
            $made = licences_generate($mentor, (int) $product['id'], $qty, $expires, 'purchase', $p['reference'], ['note' => 'Bought ' . date('Y-m-d')]);
            if ($made) {
                mentor_credit_change($mid, 'licence', -count($made), 'issue', $p['reference'], count($made) . ' keys issued for ' . $product['name'], $reviewerId);
            }
        }
    } else {
        mentor_credit_change($mid, 'scan', (int) $p['scans'], 'purchase', $p['reference'], $p['item_name'], $reviewerId);
    }
}

/**
 * Credits a mentor purchase exactly once (row lock). Licences: adds credits, then immediately issues that many
 * unassigned keys for the chosen product (consuming the credits). Scan bundle: adds scans to the pool.
 * Returns true when this call did the crediting.
 */
function mentor_purchase_complete(int $purchaseId, array $itnData): bool
{
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $p = db_one('SELECT * FROM mentor_purchases WHERE id = ? FOR UPDATE', [$purchaseId]);
        if (!$p || $p['credited_at'] !== null) {
            $pdo->commit();
            return false;
        }
        $mentor = find_mentor((int) $p['mentor_id']);
        if (!$mentor) {
            $pdo->rollBack();
            return false;
        }
        mentor_purchase_apply_credits($p, $mentor);
        db_exec(
            "UPDATE mentor_purchases SET status = 'COMPLETE', pf_payment_id = ?, pf_status = 'COMPLETE', amount_gross = ?, credited_at = ?, updated_at = ? WHERE id = ?",
            [substr((string) ($itnData['pf_payment_id'] ?? ''), 0, 40), $itnData['amount_gross'] ?? null, now(), now(), $purchaseId]
        );
        $pdo->commit();
        return true;
    } catch (Throwable $e) {
        if ($pdo->inTransaction()) {
            $pdo->rollBack();
        }
        throw $e;
    }
}

/** Scans locked up by a redeem code that can still be redeemed (returned to the pool on revoke). */
function redeem_code_outstanding(array $rc): int
{
    return max(0, (int) $rc['max_uses'] - (int) $rc['uses']) * (int) $rc['scans'];
}
