<?php
/** Student account login tokens (stored as sha256 hashes with expiry). */

function auth_issue_token(int $userId, ?string $deviceId): string
{
    $token = random_hex(32);
    $expires = date('Y-m-d H:i:s', time() + TOKEN_TTL_DAYS * 86400);
    db_exec(
        'INSERT INTO auth_tokens (user_id, token_hash, device_id, expires_at, created_at) VALUES (?, ?, ?, ?, ?)',
        [$userId, hash('sha256', $token), $deviceId, $expires, now()]
    );
    // Keep at most 10 live tokens per account.
    $old = db_all('SELECT id FROM auth_tokens WHERE user_id = ? ORDER BY id DESC LIMIT 100 OFFSET 10', [$userId]);
    foreach ($old as $r) {
        db_exec('DELETE FROM auth_tokens WHERE id = ?', [$r['id']]);
    }
    return $token;
}

/** The bearer token from the Authorization header, if any. */
function auth_bearer(): ?string
{
    $h = request_header('Authorization');
    if ($h && preg_match('/^Bearer\s+([A-Za-z0-9._-]{16,200})$/i', trim($h), $m)) {
        return $m[1];
    }
    return null;
}

/** The logged-in user row for a valid, unexpired token, else null. */
function auth_user(): ?array
{
    static $resolved = false;
    static $user = null;
    if ($resolved) {
        return $user;
    }
    $resolved = true;
    $token = auth_bearer();
    if ($token === null) {
        return null;
    }
    $row = db_one(
        "SELECT t.id AS token_id, u.* FROM auth_tokens t JOIN users u ON u.id = t.user_id
         WHERE t.token_hash = ? AND t.expires_at > ? AND u.status = 'active'",
        [hash('sha256', $token), now()]
    );
    if ($row) {
        db_exec('UPDATE auth_tokens SET last_used_at = ? WHERE id = ?', [now(), $row['token_id']]);
        unset($row['token_id'], $row['password_hash']);
        $user = $row;
    }
    return $user;
}
