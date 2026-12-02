<?php
/** Public website layout helpers. */

require_once __DIR__ . '/../api/lib/bootstrap.php';

ini_set('display_errors', DEBUG ? '1' : '0');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: strict-origin-when-cross-origin');

function e($s): string
{
    return htmlspecialchars((string) $s, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
}

/** CSRF for public forms, kept in a small session. */
function site_session(): void
{
    if (session_status() !== PHP_SESSION_ACTIVE) {
        $secure = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off');
        session_name('MAPUB');
        session_set_cookie_params(['lifetime' => 0, 'path' => '/', 'secure' => $secure, 'httponly' => true, 'samesite' => 'Lax']);
        session_start();
    }
    if (empty($_SESSION['pub_csrf'])) {
        $_SESSION['pub_csrf'] = random_hex(16);
    }
}

function download_url(): string
{
    $play = '';
    $apk = '';
    try {
        $play = setting_get('play_store_url', '');
        $apk = setting_get('apk_url', '');
    } catch (Throwable $e) {
    }
    // A direct APK (e.g. https://mentorapp.co.za/downloads/mentorapp.apk) wins over the Play Store link.
    return $apk !== '' ? $apk : ($play !== '' ? $play : '#');
}

function site_header(string $title, string $description = '', array $opts = []): void
{
    $accent = $opts['accent'] ?? null;
    ?><!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title><?= e($title) ?></title>
<?php if ($description !== ''): ?><meta name="description" content="<?= e($description) ?>"><?php endif; ?>
<link rel="stylesheet" href="<?= e(site_url('assets/site.css')) ?>">
<?php if ($accent && is_hex_color($accent)): ?><style>:root{--accent:<?= e($accent) ?>}</style><?php endif; ?>
</head>
<body class="site">
<?php if (empty($opts['bare'])): ?>
<header class="site-top">
  <div class="container nav">
    <a class="brand" href="<?= e(site_url()) ?>">Mentor<span>App</span></a>
    <nav>
      <a href="<?= e(site_url('#features')) ?>">Features</a>
      <a href="<?= e(site_url('#how')) ?>">How it works</a>
      <a href="<?= e(site_url('#pricing')) ?>">Pricing</a>
      <a href="<?= e(site_url('#apply')) ?>" class="btn btn-sm btn-primary">Become a mentor</a>
    </nav>
  </div>
</header>
<?php endif; ?>
<?php
}

function site_footer(): void
{
    ?>
<footer class="site-foot">
  <div class="container">
    <?php $support = setting_get('contact_email', SUPPORT_EMAIL) ?: SUPPORT_EMAIL; ?>
    <p>Support: <a href="mailto:<?= e($support) ?>"><?= e($support) ?></a></p>
    <p><a href="<?= e(site_url('privacy.php')) ?>">Privacy policy</a> · <a href="<?= e(site_url('terms.php')) ?>">Terms of use</a> · <a href="<?= e(site_url('admin/')) ?>">Mentor login</a></p>
    <p class="muted small">Trading forex and CFDs carries a high level of risk. Nothing on this site or in the app is financial advice.</p>
    <p class="muted small">&copy; <?= date('Y') ?> MentorApp · South Africa</p>
  </div>
</footer>
<script src="<?= e(site_url('assets/app.js')) ?>"></script>
</body>
</html>
<?php
}
