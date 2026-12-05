<?php
/** Shared dashboard layout with sidebar navigation. */

require_once __DIR__ . '/../../includes/brand.php';

function admin_nav(): array
{
    return [
        'Overview' => [
            'index.php' => 'Dashboard',
            'share.php' => 'Mentor code & share',
            'billing.php' => 'Billing & credits',
        ],
        'App' => [
            'branding.php' => 'Branding',
            'layout_style.php' => 'Layout & style',
            'settings.php' => 'Modules & support',
            'strategies.php' => 'Scanner strategies',
            'ai_key.php' => 'Gemini AI key',
            'brokers.php' => 'Broker links',
        ],
        'Store' => [
            'packs.php' => 'Scan packs',
            'plans.php' => 'Subscription plans',
            'codes.php' => 'Redeem codes',
            'payments.php' => 'Payments',
        ],
        'Students' => [
            'students.php' => 'Students',
            'scans.php' => 'Scan log & usage',
        ],
        'Signals' => [
            'products.php' => 'Products / channels',
            'licenses.php' => 'Licence keys',
            'signals.php' => 'Signals',
            'copier.php' => 'MT5 copier',
        ],
        'Content' => [
            'messages.php' => 'Messages',
            'news.php' => 'News',
        ],
    ];
}

function admin_header(string $title): void
{
    $admin = current_admin();
    $mentor = current_mentor_or_null();
    $page = basename($_SERVER['SCRIPT_NAME'] ?? '');
    ?><!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<title><?= h($title) ?> · MentorApp Dashboard</title>
<?php brand_favicons(); ?>
<link rel="stylesheet" href="<?= h(site_asset_url('assets/site.css')) ?>">
</head>
<body class="admin">
<header class="admin-top">
  <button class="nav-toggle" type="button" aria-label="Menu" onclick="document.body.classList.toggle('nav-open')">&#9776;</button>
  <a class="brand" href="index.php"><?php brand_logo(); ?></a>
  <?php if ($mentor): ?><span class="pill"><?= h($mentor['app_name']) ?> · <?= h($mentor['code']) ?></span>
    <a class="pill" href="billing.php" title="Scan pool / licence credits">&#9889; <?= number_format((int) $mentor['scan_credits']) ?> scans · &#128273; <?= (int) $mentor['licence_credits'] ?></a><?php endif; ?>
  <span class="spacer"></span>
  <?php if ($admin): ?>
    <a href="account.php" class="muted small"><?= h($admin['email']) ?></a>
    <a href="logout.php" class="btn btn-sm">Log out</a>
  <?php endif; ?>
</header>
<div class="admin-wrap">
<?php if ($admin): ?>
<nav class="sidebar">
  <?php if ($admin['role'] === 'superadmin'): ?>
    <div class="nav-group">Super admin</div>
    <?php foreach (['super_mentors.php' => 'Mentors', 'super_credits.php' => 'Credits & purchases', 'super_applications.php' => 'Applications', 'super_settings.php' => 'Platform settings'] as $f => $label): ?>
      <a href="<?= h($f) ?>" class="<?= $page === $f ? 'active' : '' ?>"><?= h($label) ?></a>
    <?php endforeach; ?>
  <?php endif; ?>
  <?php if ($mentor): ?>
    <?php foreach (admin_nav() as $group => $items): ?>
      <div class="nav-group"><?= h($group) ?></div>
      <?php foreach ($items as $f => $label): ?>
        <a href="<?= h($f) ?>" class="<?= $page === $f ? 'active' : '' ?>"><?= h($label) ?></a>
      <?php endforeach; ?>
    <?php endforeach; ?>
  <?php endif; ?>
  <div class="nav-group">Account</div>
  <a href="account.php" class="<?= $page === 'account.php' ? 'active' : '' ?>">Profile &amp; password</a>
</nav>
<?php endif; ?>
<main class="admin-main">
  <h1><?= h($title) ?></h1>
  <?php foreach (flashes() as [$type, $msg]): ?>
    <div class="alert alert-<?= h($type) ?>"><?= h($msg) ?></div>
  <?php endforeach; ?>
<?php
}

function admin_footer(): void
{
    ?>
</main>
</div>
<script src="<?= h(site_asset_url('assets/app.js')) ?>"></script>
</body>
</html>
<?php
}
