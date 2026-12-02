<?php
/** Dashboard bootstrap: sessions, CSRF, login checks, flash messages, escaping. */

require_once __DIR__ . '/../../api/lib/bootstrap.php';

ini_set('display_errors', DEBUG ? '1' : '0');
header('X-Frame-Options: DENY');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: same-origin');

if (session_status() !== PHP_SESSION_ACTIVE) {
    $secure = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off') || (($_SERVER['SERVER_PORT'] ?? '') == 443);
    session_name('MASESS');
    session_set_cookie_params([
        'lifetime' => 0,
        'path' => '/',
        'secure' => $secure,
        'httponly' => true,
        'samesite' => 'Lax', // Lax so the PayFast return to admin/billing.php keeps the session; POSTs are CSRF-protected
    ]);
    ini_set('session.use_strict_mode', '1');
    session_start();
}

function h($s): string
{
    return htmlspecialchars((string) $s, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
}

function csrf_token(): string
{
    if (empty($_SESSION['csrf'])) {
        $_SESSION['csrf'] = random_hex(32);
    }
    return $_SESSION['csrf'];
}

function csrf_field(): string
{
    return '<input type="hidden" name="csrf" value="' . h(csrf_token()) . '">';
}

/** Rejects any POST without the session's CSRF token. */
function csrf_check(): void
{
    if (($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'POST') {
        $t = (string) ($_POST['csrf'] ?? '');
        if ($t === '' || !hash_equals(csrf_token(), $t)) {
            http_response_code(400);
            exit('Your session expired or the form was tampered with. Go back, reload the page and try again.');
        }
    }
}

function flash(string $type, string $msg): void
{
    $_SESSION['flash'][] = [$type, $msg];
}

function flashes(): array
{
    $f = $_SESSION['flash'] ?? [];
    unset($_SESSION['flash']);
    return $f;
}

function redirect(string $url): void
{
    header('Location: ' . $url);
    exit;
}

function post(string $k, $default = '')
{
    return $_POST[$k] ?? $default;
}

function post_str(string $k, int $max = 255): string
{
    return clean_str($_POST[$k] ?? '', $max);
}

function post_int(string $k, int $default = 0): int
{
    $v = $_POST[$k] ?? null;
    return is_numeric($v) ? (int) $v : $default;
}

function post_float(string $k, float $default = 0.0): float
{
    $v = $_POST[$k] ?? null;
    return is_numeric($v) ? (float) $v : $default;
}

function post_bool(string $k): int
{
    return !empty($_POST[$k]) ? 1 : 0;
}

/** Logged-in admin row (refreshed from DB every request), or null. */
function current_admin(): ?array
{
    static $admin = false;
    if ($admin !== false) {
        return $admin;
    }
    $admin = null;
    if (!empty($_SESSION['admin_id'])) {
        $row = db_one("SELECT * FROM admins WHERE id = ? AND status = 'active'", [(int) $_SESSION['admin_id']]);
        if ($row) {
            $admin = $row;
        } else {
            unset($_SESSION['admin_id']);
        }
    }
    return $admin;
}

function is_super(): bool
{
    $a = current_admin();
    return $a && $a['role'] === 'superadmin';
}

/** Requires a login; forces the password change first when flagged. */
function require_login(): array
{
    $a = current_admin();
    if (!$a) {
        redirect('login.php');
    }
    $page = basename($_SERVER['SCRIPT_NAME'] ?? '');
    if ((int) $a['must_change_password'] === 1 && $page !== 'account.php' && $page !== 'logout.php') {
        flash('info', 'Please choose a new password before continuing.');
        redirect('account.php');
    }
    return $a;
}

function require_super(): array
{
    $a = require_login();
    if ($a['role'] !== 'superadmin') {
        http_response_code(403);
        exit('Super admin only.');
    }
    return $a;
}

/**
 * The mentor this dashboard page edits: a mentor admin's own mentor, or the mentor a super admin
 * chose to manage. Redirects a super admin without a selection to the mentors list.
 */
function require_mentor(): array
{
    $a = require_login();
    if ($a['role'] === 'superadmin') {
        $mid = (int) ($_SESSION['act_mentor_id'] ?? 0);
        if ($mid <= 0) {
            flash('info', 'Choose a mentor to manage first.');
            redirect('super_mentors.php');
        }
    } else {
        $mid = (int) $a['mentor_id'];
    }
    $m = find_mentor($mid);
    if (!$m) {
        unset($_SESSION['act_mentor_id']);
        http_response_code(404);
        exit('Mentor not found.');
    }
    return $m;
}

/** Mentor for the sidebar (no redirect). */
function current_mentor_or_null(): ?array
{
    $a = current_admin();
    if (!$a) {
        return null;
    }
    $mid = $a['role'] === 'superadmin' ? (int) ($_SESSION['act_mentor_id'] ?? 0) : (int) $a['mentor_id'];
    return $mid > 0 ? find_mentor($mid) : null;
}

function admin_login(array $admin): void
{
    session_regenerate_id(true);
    $_SESSION['admin_id'] = (int) $admin['id'];
    unset($_SESSION['act_mentor_id']);
    db_exec('UPDATE admins SET last_login_at = ? WHERE id = ?', [now(), $admin['id']]);
}

function money($v): string
{
    return 'R' . number_format((float) $v, 2, '.', ' ');
}

function checked($v): string
{
    return (int) $v === 1 ? ' checked' : '';
}

function selected($a, $b): string
{
    return (string) $a === (string) $b ? ' selected' : '';
}

/** Simple pager: returns [limit, offset, page]. */
function pager(int $perPage = 50): array
{
    $page = max(1, (int) ($_GET['page'] ?? 1));
    return [$perPage, ($page - 1) * $perPage, $page];
}

function pager_links(int $page, int $count, int $perPage, array $query = []): string
{
    $html = '<div class="pager">';
    if ($page > 1) {
        $html .= '<a class="btn btn-sm" href="?' . h(http_build_query(array_merge($query, ['page' => $page - 1]))) . '">&larr; Newer</a>';
    }
    if ($count >= $perPage) {
        $html .= '<a class="btn btn-sm" href="?' . h(http_build_query(array_merge($query, ['page' => $page + 1]))) . '">Older &rarr;</a>';
    }
    return $html . '</div>';
}

/** Generates a strong temporary password. */
function temp_password(): string
{
    return random_code(4) . '-' . random_code(4) . '-' . random_code(4);
}
