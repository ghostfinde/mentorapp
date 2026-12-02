<?php
/** Small shared helpers (URLs, random strings, settings, validation). */

function site_url(string $path = ''): string
{
    return rtrim(SITE_URL, '/') . '/' . ltrim($path, '/');
}

/**
 * Absolute https URL for a stored upload path ("products/abc.png", "uploads/products/abc.png")
 * or null. Absolute URLs pass through unchanged.
 */
function upload_url(?string $path): ?string
{
    if ($path === null) {
        return null;
    }
    $path = trim($path);
    if ($path === '') {
        return null;
    }
    if (preg_match('~^https?://~i', $path)) {
        return $path;
    }
    $path = ltrim($path, '/');
    if (strpos($path, 'uploads/') === 0) {
        $path = substr($path, 8);
    }
    return site_url('uploads/' . $path);
}

function random_hex(int $bytes = 16): string
{
    return bin2hex(random_bytes($bytes));
}

/** Uppercase code from an unambiguous alphabet (no 0/O/1/I). */
function random_code(int $len = 8): string
{
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    $out = '';
    $max = strlen($alphabet) - 1;
    for ($i = 0; $i < $len; $i++) {
        $out .= $alphabet[random_int(0, $max)];
    }
    return $out;
}

function client_ip(): string
{
    // cPanel/Apache: REMOTE_ADDR is the real client unless behind a proxy you control.
    $ip = $_SERVER['REMOTE_ADDR'] ?? '0.0.0.0';
    return substr($ip, 0, 45);
}

function is_hex_color($s): bool
{
    return is_string($s) && preg_match('/^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$/', $s) === 1;
}

function normalise_mentor_code($code): string
{
    return strtoupper(preg_replace('/[^A-Za-z0-9]/', '', (string) $code));
}

function valid_device_id($id): bool
{
    return is_string($id) && preg_match('/^[A-Za-z0-9._:-]{6,64}$/', $id) === 1;
}

function setting_get(string $key, string $default = ''): string
{
    static $cache = null;
    if ($cache === null) {
        $cache = [];
        try {
            foreach (db_all('SELECT k, v FROM platform_settings') as $r) {
                $cache[$r['k']] = (string) $r['v'];
            }
        } catch (Throwable $e) {
            $cache = [];
        }
    }
    return array_key_exists($key, $cache) ? $cache[$key] : $default;
}

function setting_set(string $key, string $value): void
{
    db_exec(
        'INSERT INTO platform_settings (k, v, updated_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE v = VALUES(v), updated_at = VALUES(updated_at)',
        [$key, $value, now()]
    );
}

/** Trimmed string limited to $max characters (multibyte safe), or '' for non-strings. */
function clean_str($v, int $max = 255): string
{
    if (is_int($v) || is_float($v)) {
        $v = (string) $v;
    }
    if (!is_string($v)) {
        return '';
    }
    $v = trim($v);
    return function_exists('mb_substr') ? mb_substr($v, 0, $max, 'UTF-8') : substr($v, 0, $max);
}

function is_valid_url($u): bool
{
    return is_string($u) && preg_match('~^https?://~i', $u) === 1 && filter_var($u, FILTER_VALIDATE_URL) !== false;
}

/** "Y-m-d H:i:s" → epoch milliseconds. */
function epoch_ms(?string $dt): int
{
    if (!$dt) {
        return 0;
    }
    $t = strtotime($dt);
    return $t === false ? 0 : $t * 1000;
}
