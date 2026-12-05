<?php
/** Public website layout helpers. */

require_once __DIR__ . '/../api/lib/bootstrap.php';
require_once __DIR__ . '/brand.php';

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
    $home = !empty($opts['home']);
    $containerClass = $home ? 'home-container' : 'container';
    $activePage = $opts['active'] ?? '';
    $navLinks = $home
        ? ['#how' => 'How It Works', '#features' => 'Features', '#ai-tools' => 'AI Tools', '#pricing' => 'Pricing']
        : ['#features' => 'Features', '#how' => 'How it works', '#pricing' => 'Pricing'];
    ?><!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title><?= e($title) ?></title>
<?php if (!empty($opts['noindex'])): ?><meta name="robots" content="noindex,nofollow"><?php endif; ?>
<?php if ($description !== ''): ?><meta name="description" content="<?= e($description) ?>"><?php endif; ?>
<?php brand_favicons(); ?>
<link rel="stylesheet" href="<?= e(site_asset_url('assets/site.css')) ?>">
<?php if ($home): ?>
<link rel="stylesheet" href="<?= e(site_asset_url('assets/home.css')) ?>">
<script src="<?= e(site_asset_url('assets/home.js')) ?>" defer></script>
<?php endif; ?>
<?php if ($accent && is_hex_color($accent)): ?><style>:root{--accent:<?= e($accent) ?>}</style><?php endif; ?>
</head>
<body class="site<?= $home ? ' home-page' : '' ?>">
<?php if (empty($opts['bare'])): ?>
<?php
$telegramUrl = setting_get('telegram_url');
$telegramDirect = is_valid_url($telegramUrl);
if (!$telegramDirect) {
    $telegramUrl = 'https://t.me/share/url?url=' . rawurlencode(site_url());
}
$telegramLabel = $telegramDirect ? 'MentorApp on Telegram' : 'Share MentorApp on Telegram';
?>
<header class="site-top<?= $home ? ' home-header' : '' ?>">
  <div class="<?= $containerClass ?> site-nav">
    <nav class="site-utility" aria-label="Quick links">
      <a href="<?= e(site_url('admin/login.php')) ?>"<?= $activePage === 'login' ? ' aria-current="page"' : '' ?>>Login</a>
      <a href="<?= e(site_url('shop.php')) ?>"<?= $activePage === 'shop' ? ' aria-current="page"' : '' ?>>Shop</a>
      <a class="site-telegram" href="<?= e($telegramUrl) ?>" aria-label="<?= e($telegramLabel) ?>" title="<?= e($telegramLabel) ?>">
        <img src="<?= e(site_url('assets/brand/telegram.svg')) ?>" width="17" height="17" alt="">
      </a>
    </nav>
    <a class="brand site-brand" href="<?= e(site_url()) ?>">
      <?php brand_logo(); ?>
      <img class="site-brand-mark" src="<?= e(site_url('favicon.svg')) ?>" alt="MentorApp" width="34" height="34">
    </a>
    <nav class="site-nav-links" aria-label="Main navigation">
      <?php foreach ($navLinks as $path => $label): ?>
        <a href="<?= e(site_url($path)) ?>"><?= e($label) ?></a>
      <?php endforeach; ?>
    </nav>
    <div class="site-actions">
      <a class="site-action site-action-primary" href="<?= e(site_url('#apply')) ?>"><?= $home ? 'Become a Mentor' : 'Become a mentor' ?></a>
    </div>
    <details class="site-nav-menu">
      <summary aria-label="Menu">
        <span></span><span></span><span></span>
      </summary>
      <nav class="site-nav-menu-links" aria-label="Main navigation">
        <?php foreach ($navLinks as $path => $label): ?>
          <a href="<?= e(site_url($path)) ?>"><?= e($label) ?></a>
        <?php endforeach; ?>
      </nav>
    </details>
  </div>
</header>
<?php endif; ?>
<?php
}

function site_trading_notice(): void
{
    ?>
<aside class="site-trading-notice" aria-label="Trading risk">
  <p>Trading forex and CFDs carries a high level of risk. Nothing on this site or in the app is financial advice.</p>
  <a href="<?= e(site_url('terms.php')) ?>">Trading risk and terms</a>
</aside>
<?php
}

function site_footer(): void
{
    $footerLinks = [
        'Product' => [
            'Features' => site_url('#features'),
            'How It Works' => site_url('#how'),
            'Pricing' => site_url('#pricing'),
        ],
        'Mentor Access' => [
            'Become a Mentor' => site_url('#apply'),
            'Mentor Login' => site_url('admin/'),
            'Support' => 'mailto:support@mentorapp.co.za',
        ],
        'Legal' => [
            'Privacy Policy' => site_url('privacy.php'),
            'Terms of Use' => site_url('terms.php'),
        ],
    ];
    ?>
<footer class="site-foot">
  <div class="home-container">
    <div class="site-foot-grid">
      <div class="site-foot-brand">
        <a class="site-foot-logo" href="<?= e(site_url()) ?>"><img src="<?= e(site_url('favicon.svg')) ?>" alt="MentorApp home" width="44" height="44"></a>
        <p>Give your community a branded app, publish a page to attract new members, and manage what you offer from one workspace.</p>
      </div>
      <?php foreach ($footerLinks as $heading => $links): ?>
        <nav class="site-foot-links" aria-label="<?= e($heading) ?>">
          <h2><?= e($heading) ?></h2>
          <ul role="list">
            <?php foreach ($links as $label => $href): ?>
              <li><a href="<?= e($href) ?>"><?= e($label) ?></a></li>
            <?php endforeach; ?>
          </ul>
        </nav>
      <?php endforeach; ?>
    </div>
    <p class="site-foot-copyright">&copy; <?= date('Y') ?> MentorApp · South Africa</p>
  </div>
</footer>
<script src="<?= e(site_asset_url('assets/app.js')) ?>"></script>
</body>
</html>
<?php
}
