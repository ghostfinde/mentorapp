<?php
/**
 * Who is calling: mentor (by code), student (per mentor per device, linked to an account when a
 * valid Bearer token is present) and licences.
 */

function find_mentor_by_code(string $code): ?array
{
    $code = normalise_mentor_code($code);
    if ($code === '') {
        return null;
    }
    return db_one('SELECT * FROM mentors WHERE code = ?', [$code]);
}

function find_mentor(int $id): ?array
{
    return db_one('SELECT * FROM mentors WHERE id = ?', [$id]);
}

/** The mentor code sent by the app: body value wins over the header, then ?code=. */
function request_mentor_code(): string
{
    $b = body();
    foreach (['mentor_code'] as $k) {
        if (isset($b[$k]) && is_string($b[$k]) && $b[$k] !== '') {
            return normalise_mentor_code($b[$k]);
        }
    }
    $h = request_header('X-Mentor-Code');
    if ($h) {
        return normalise_mentor_code($h);
    }
    foreach (['mentor_code', 'code'] as $k) {
        if (isset($_GET[$k]) && is_string($_GET[$k]) && $_GET[$k] !== '') {
            return normalise_mentor_code($_GET[$k]);
        }
    }
    return '';
}

/** The active mentor for this request, or a JSON error. */
function api_mentor(): array
{
    $code = request_mentor_code();
    if ($code === '') {
        fail('INVALID_CODE', 'No mentor code was sent. Enter the code your mentor gave you.', 404);
    }
    $m = find_mentor_by_code($code);
    if (!$m) {
        fail('INVALID_CODE', 'That mentor code was not found.', 404);
    }
    if ($m['status'] !== 'active') {
        fail('MENTOR_INACTIVE', "This mentor's app is not active right now. Ask your mentor for a new code.", 403);
    }
    return $m;
}

/** The device id: body wins over the X-Device-Id header. */
function request_device_id(): string
{
    $b = body();
    $d = (isset($b['device_id']) && is_string($b['device_id'])) ? $b['device_id'] : '';
    if ($d === '') {
        $d = (string) (request_header('X-Device-Id') ?? '');
    }
    if ($d === '' && is_string($_GET['device_id'] ?? null)) {
        $d = $_GET['device_id'];
    }
    return trim($d);
}

/**
 * The student row for (mentor, this device / this account). Created on first sight with the
 * mentor's free scans. When the Bearer token is valid the account's row is used, so a balance
 * follows the account across devices for this mentor.
 */
function api_student(array $mentor): array
{
    $deviceId = request_device_id();
    if (!valid_device_id($deviceId)) {
        fail('NO_DEVICE', 'The app did not identify this device. Please update the app.', 400);
    }
    $user = auth_user();
    $mid = (int) $mentor['id'];
    $student = null;

    if ($user) {
        $uid = (int) $user['id'];
        $student = db_one('SELECT * FROM students WHERE mentor_id = ? AND user_id = ?', [$mid, $uid]);
        if (!$student) {
            // Adopt this device's anonymous row for the account, if it has one.
            $dev = db_one('SELECT * FROM students WHERE mentor_id = ? AND device_id = ?', [$mid, $deviceId]);
            if ($dev && $dev['user_id'] === null) {
                db_exec('UPDATE students SET user_id = ? WHERE id = ? AND user_id IS NULL', [$uid, $dev['id']]);
                $student = db_one('SELECT * FROM students WHERE id = ?', [$dev['id']]);
                if ($student && (int) $student['user_id'] !== $uid) {
                    $student = null;
                }
            }
            if (!$student && !$dev) {
                $student = student_create($mentor, $deviceId, $uid);
            }
            if (!$student) {
                // This device's row belongs to another account: give the account its own row,
                // keyed by a synthetic device id so (mentor, device) stays unique.
                $student = student_create($mentor, 'acct-' . $uid, $uid);
            }
        }
    } else {
        $student = db_one('SELECT * FROM students WHERE mentor_id = ? AND device_id = ?', [$mid, $deviceId]);
        if (!$student) {
            $student = student_create($mentor, $deviceId, null);
        }
    }

    $ver = substr((string) (request_header('X-App-Version') ?? ''), 0, 30);
    db_exec('UPDATE students SET last_seen = ?, last_ip = ?, app_version = ? WHERE id = ?', [now(), client_ip(), $ver !== '' ? $ver : $student['app_version'], $student['id']]);
    return $student;
}

/**
 * Creates the student row. Free scans come out of the mentor's scan pool: the student gets
 * min(free_scans, pool) scans, and 0 when the pool is empty.
 */
function student_create(array $mentor, string $deviceId, ?int $userId): array
{
    $mid = (int) $mentor['id'];
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $pool = (int) db_val('SELECT scan_credits FROM mentors WHERE id = ? FOR UPDATE', [$mid]);
        $free = max(0, min((int) $mentor['free_scans'], $pool));
        $n = db_exec(
            'INSERT IGNORE INTO students (mentor_id, device_id, user_id, balance, free_granted, first_seen, last_seen, last_ip)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?)',
            [$mid, $deviceId, $userId, $free, $free, now(), now(), client_ip()]
        );
        $row = db_one('SELECT * FROM students WHERE mentor_id = ? AND device_id = ?', [$mid, $deviceId]);
        if ($n > 0 && $row && $free > 0) {
            mentor_credit_change($mid, 'scan', -$free, 'free_scans', 'student:' . $row['id'], 'Welcome scans for a new student');
            ledger_add($mid, (int) $row['id'], $free, 'free', null, 'Welcome scans (from mentor pool)');
        }
        $pdo->commit();
    } catch (Throwable $e) {
        if ($pdo->inTransaction()) {
            $pdo->rollBack();
        }
        throw $e;
    }
    if (!$row) {
        fail('SERVER_ERROR', 'Could not create your student profile.', 500);
    }
    return $row;
}

function student_balance(int $studentId): int
{
    return (int) db_val('SELECT balance FROM students WHERE id = ?', [$studentId]);
}

function ledger_add(int $mentorId, int $studentId, int $delta, string $reason, ?string $ref = null, ?string $note = null, ?int $adminId = null): void
{
    db_exec(
        'INSERT INTO scan_ledger (mentor_id, student_id, delta, reason, ref, note, admin_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)',
        [$mentorId, $studentId, $delta, $reason, $ref, $note !== null ? substr($note, 0, 255) : null, $adminId, now()]
    );
}

/** Atomically spends one scan. Returns false when the balance is 0. */
function student_debit_one(array $student, string $reason, ?string $ref = null): bool
{
    $n = db_exec('UPDATE students SET balance = balance - 1, total_used = total_used + 1 WHERE id = ? AND balance > 0', [$student['id']]);
    if ($n !== 1) {
        return false;
    }
    ledger_add((int) $student['mentor_id'], (int) $student['id'], -1, $reason, $ref);
    return true;
}

/** Adds scans (purchase, redeem, refund, admin). */
function student_credit(array $student, int $scans, string $reason, ?string $ref = null, ?string $note = null, ?int $adminId = null): void
{
    if ($scans === 0) {
        return;
    }
    if ($reason === 'purchase') {
        db_exec('UPDATE students SET balance = balance + ?, total_purchased = total_purchased + ? WHERE id = ?', [$scans, $scans, $student['id']]);
    } elseif ($reason === 'refund') {
        db_exec('UPDATE students SET balance = balance + ?, total_used = GREATEST(0, total_used - ?) WHERE id = ?', [$scans, $scans, $student['id']]);
    } else {
        db_exec('UPDATE students SET balance = GREATEST(0, balance + ?) WHERE id = ?', [$scans, $student['id']]);
    }
    ledger_add((int) $student['mentor_id'], (int) $student['id'], $scans, $reason, $ref, $note, $adminId);
}

/** Free scans not yet used (free scans are spent first). */
function student_free_remaining(array $student): int
{
    $s = db_one('SELECT balance, free_granted, total_used FROM students WHERE id = ?', [$student['id']]);
    if (!$s) {
        return 0;
    }
    return max(0, min((int) $s['balance'], (int) $s['free_granted'] - (int) $s['total_used']));
}

/** Active subscription for a student, or null. */
function student_subscription(array $student): ?array
{
    $s = db_one('SELECT subscription_type, subscription_expires_at FROM students WHERE id = ?', [$student['id']]);
    if (!$s || !$s['subscription_expires_at'] || strtotime($s['subscription_expires_at']) <= time()) {
        return null;
    }
    $secs = strtotime($s['subscription_expires_at']) - time();
    return [
        'type' => $s['subscription_type'] ?: 'Subscription',
        'expires_at' => date('Y-m-d H:i:s', strtotime($s['subscription_expires_at'])),
        'days_left' => (int) ceil($secs / 86400),
    ];
}

/** Extends from max(now, current expiry). */
function student_extend_subscription(array $student, int $days, string $type): void
{
    $cur = db_val('SELECT subscription_expires_at FROM students WHERE id = ?', [$student['id']]);
    $base = time();
    if ($cur && strtotime($cur) > $base) {
        $base = strtotime($cur);
    }
    $new = date('Y-m-d H:i:s', $base + $days * 86400);
    db_exec('UPDATE students SET subscription_type = ?, subscription_expires_at = ? WHERE id = ?', [substr($type, 0, 80), $new, $student['id']]);
}

// ─── Licences ──────────────────────────────────────────────────────────────

/**
 * Looks up a licence; with $mentorId only that mentor's licences match.
 * Returns ['license' => row|null, 'status' => 'ok'|'invalid'|'expired'|'revoked'].
 */
function license_lookup(string $key, ?int $mentorId = null): array
{
    $key = trim($key);
    if ($key === '' || strlen($key) > 64) {
        return ['license' => null, 'status' => 'invalid'];
    }
    $sql = 'SELECT l.*, p.name AS product_name, p.api_code,
                   COALESCE(l.subscription_required, p.requires_subscription) AS requires_subscription, p.description AS product_description,
                   p.image_path, p.logo_path, p.platform, p.price, p.active AS product_active,
                   (SELECT d.device_id FROM license_devices d WHERE d.license_id = l.id ORDER BY d.id LIMIT 1) AS bound_device_id
            FROM licenses l JOIN products p ON p.id = l.product_id WHERE l.license_key = ?';
    $params = [$key];
    if ($mentorId !== null) {
        $sql .= ' AND l.mentor_id = ?';
        $params[] = $mentorId;
    }
    $l = db_one($sql, $params);
    if (!$l) {
        return ['license' => null, 'status' => 'invalid'];
    }
    if ($l['status'] !== 'active') {
        return ['license' => $l, 'status' => 'revoked'];
    }
    if ($l['expires_at'] && strtotime($l['expires_at'] . ' 23:59:59') < time()) {
        return ['license' => $l, 'status' => 'expired'];
    }
    return ['license' => $l, 'status' => 'ok'];
}

/** Serializes first activation on the licence row. Later requests can only refresh the first device. */
function license_bind_device(int $licenseId, string $deviceId): bool
{
    if (!valid_device_id($deviceId)) {
        return false;
    }
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $license = db_one("SELECT id FROM licenses WHERE id = ? AND status = 'active' AND (expires_at IS NULL OR expires_at >= ?) FOR UPDATE",
            [$licenseId, date('Y-m-d')]);
        if (!$license) {
            $pdo->rollBack();
            return false;
        }
        $first = db_one('SELECT id, device_id FROM license_devices WHERE license_id = ? ORDER BY id LIMIT 1 FOR UPDATE', [$licenseId]);
        if ($first && !hash_equals($first['device_id'], $deviceId)) {
            $pdo->rollBack();
            return false;
        }
        if ($first) {
            db_exec('UPDATE license_devices SET last_seen = ? WHERE id = ?', [now(), $first['id']]);
        } else {
            db_exec('INSERT INTO license_devices (license_id, device_id, first_seen, last_seen) VALUES (?, ?, ?, ?)',
                [$licenseId, $deviceId, now(), now()]);
        }
        $pdo->commit();
        return true;
    } catch (Throwable $e) {
        if ($pdo->inTransaction()) {
            $pdo->rollBack();
        }
        throw $e;
    }
}

function license_matches_device(array $license, string $deviceId): bool
{
    return valid_device_id($deviceId) && $license['bound_device_id'] !== null
        && hash_equals($license['bound_device_id'], $deviceId);
}

function license_subscription_active(int $mentorId, string $deviceId): bool
{
    $student = db_one('SELECT * FROM students WHERE mentor_id = ? AND device_id = ?', [$mentorId, $deviceId]);
    if ($student && student_subscription($student)) {
        return true;
    }

    $user = auth_user();
    $student = $user ? db_one('SELECT * FROM students WHERE mentor_id = ? AND user_id = ?', [$mentorId, $user['id']]) : null;
    return $student !== null && student_subscription($student) !== null;
}

/** Released clients may poll by product code after binding a key to their device. */
function license_product_matches_device(array $product, string $deviceId): bool
{
    if (!valid_device_id($deviceId)) {
        return false;
    }
    $requiresSubscription = db_val(
        "SELECT MIN(COALESCE(l.subscription_required, ?)) FROM licenses l
         JOIN license_devices d ON d.id = (SELECT MIN(first_device.id) FROM license_devices first_device WHERE first_device.license_id = l.id)
         WHERE l.product_id = ? AND l.mentor_id = ? AND l.status = 'active' AND (l.expires_at IS NULL OR l.expires_at >= ?)
           AND BINARY d.device_id = ?",
        [$product['requires_subscription'], $product['id'], $product['mentor_id'], date('Y-m-d'), $deviceId]
    );
    return $requiresSubscription !== null
        && ((int) $requiresSubscription === 0 || license_subscription_active((int) $product['mentor_id'], $deviceId));
}

/** Return an assigned key only to its original device, or before the first activation. */
function license_key_for_account(int $userId, string $email, string $deviceId): ?string
{
    if (!valid_device_id($deviceId)) {
        return null;
    }
    return db_val(
        "SELECT l.license_key FROM licenses l
         LEFT JOIN license_devices d ON d.id = (SELECT MIN(first_device.id) FROM license_devices first_device WHERE first_device.license_id = l.id)
         WHERE (l.user_id = ? OR l.user_email = ?) AND l.status = 'active' AND (l.expires_at IS NULL OR l.expires_at >= ?)
           AND (d.id IS NULL OR BINARY d.device_id = ?) ORDER BY l.id DESC LIMIT 1",
        [$userId, $email, date('Y-m-d'), $deviceId]
    );
}

/** For messages/*: optional licence of this mentor, valid on the requesting device. */
function api_optional_license(array $mentor): ?array
{
    $key = clean_str(input('license_key', ''), 64);
    if ($key === '') {
        return null;
    }
    $r = license_lookup($key, (int) $mentor['id']);
    if ($r['status'] === 'expired') {
        fail('LICENSE_EXPIRED', 'Your licence has expired. Renew it with your mentor.', 403);
    }
    if ($r['status'] !== 'ok') {
        fail('LICENSE_INVALID', 'That licence key is not valid for this mentor.', 403);
    }
    if (!license_matches_device($r['license'], request_device_id())) {
        fail('LICENSE_DEVICE', 'This licence can only be used on the device where it was first activated.', 403);
    }
    return $r['license'];
}
