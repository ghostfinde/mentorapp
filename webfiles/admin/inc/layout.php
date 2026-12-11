<?php
/** Shared dashboard layout with sidebar navigation. */

require_once __DIR__ . '/../../includes/brand.php';
require_once __DIR__ . '/../../api/lib/mentor_eft.php';

function admin_nav(): array
{
    return [
        'Overview' => [
            'index.php' => 'Dashboard',
            'share.php' => 'Mentor code & share',
        ],
        'Billing' => [
            'pack_orders.php' => 'Mentor billing',
            'billing.php' => 'Platform credits',
        ],
        'App' => [
            'branding.php' => 'Customize app',
            'settings.php' => 'Modules & support',
            'strategies.php' => 'Scanner strategies',
            'brokers.php' => 'Broker links',
        ],
        'Store' => [
            'packs.php' => 'Scan packs',
            'plans.php' => 'Subscription plans',
            'codes.php' => 'Redeem codes',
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
            'messages.php' => 'Broadcasts',
            'student_chat.php' => 'Student chat',
            'news.php' => 'News',
        ],
    ];
}

function admin_header(string $title, array $styles = []): void
{
    $admin = current_admin();
    $mentor = current_mentor_or_null();
    $page = basename($_SERVER['SCRIPT_NAME'] ?? '');
    $eftNotices = ($admin['role'] ?? '') === 'superadmin' && mentor_eft_notices_installed() ? mentor_eft_notices() : null;
    $eftCount = $eftNotices ? array_sum($eftNotices) : 0;
    $eftLabel = $eftCount ? mentor_eft_notice_text($eftNotices) : '';
    ?><!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<title><?= h($title) ?> · MentorApp Dashboard</title>
<?php brand_favicons(); ?>
<link rel="stylesheet" href="<?= h(site_asset_url('assets/site.css')) ?>">
<link rel="stylesheet" href="<?= h(site_asset_url('assets/dashboard-light.css')) ?>">
<?php foreach ($styles as $style): ?>
<link rel="stylesheet" href="<?= h(site_asset_url($style)) ?>">
<?php endforeach; ?>
</head>
<body class="admin">
<a class="admin-skip btn btn-primary" href="#dashboard-content">Skip to content</a>
<header class="admin-top">
  <?php if ($admin): ?>
    <button class="nav-toggle" type="button" aria-label="<?= h('Dashboard menu' . ($eftLabel ? ', ' . $eftLabel : '')) ?>" aria-controls="dashboard-nav" aria-expanded="false">
      &#9776;
      <?php if ($eftNotices !== null): ?><span class="admin-notice-count" data-eft-count aria-hidden="true"<?= $eftCount ? '' : ' hidden' ?>><?= $eftCount > 99 ? '99+' : $eftCount ?></span><?php endif; ?>
    </button>
  <?php endif; ?>
  <a class="brand" href="index.php"><?php brand_logo(); ?></a>
  <?php if ($mentor): ?><span class="pill"><?= h($mentor['app_name']) ?> · <?= h($mentor['code']) ?></span>
    <a class="pill" href="billing.php" title="Scan pool / licence credits">&#9889; <?= number_format((int) $mentor['scan_credits']) ?> scans · &#128273; <?= (int) $mentor['licence_credits'] ?></a><?php endif; ?>
  <span class="spacer"></span>
  <?php if ($admin): ?>
    <a href="account.php" class="admin-account muted small" title="<?= h($admin['email']) ?>"><?= h($admin['email']) ?></a>
    <a href="logout.php" class="btn btn-sm">Log out</a>
  <?php endif; ?>
</header>
<div class="admin-wrap">
<?php if ($admin): ?>
<div class="admin-scrim" aria-hidden="true"></div>
<nav class="sidebar" id="dashboard-nav" aria-label="Dashboard navigation">
  <?php if ($admin['role'] === 'superadmin'): ?>
    <div class="nav-group">Super admin</div>
    <?php foreach (['super_mentors.php' => 'Mentors', 'super_credits.php' => 'Credits & purchases', 'super_eft.php' => 'Bank transfers', 'super_applications.php' => 'Applications', 'super_settings.php' => 'Platform settings'] as $f => $label): ?>
      <a href="<?= h($f) ?>" <?= $page === $f ? 'class="active" aria-current="page"' : '' ?>
        <?php if ($f === 'super_eft.php' && $eftNotices !== null): ?>
          data-eft-notices="super_eft.php?notices=1" aria-label="<?= h($label . ($eftLabel ? ', ' . $eftLabel : '')) ?>"
        <?php endif; ?>>
        <?= h($label) ?>
        <?php if ($f === 'super_eft.php' && $eftNotices !== null): ?>
          <span class="admin-notice-count" data-eft-count aria-hidden="true"<?= $eftCount ? '' : ' hidden' ?>><?= $eftCount > 99 ? '99+' : $eftCount ?></span>
        <?php endif; ?>
      </a>
    <?php endforeach; ?>
  <?php endif; ?>
  <?php if ($mentor): ?>
    <?php foreach (admin_nav() as $group => $items): ?>
      <div class="nav-group"><?= h($group) ?></div>
      <?php foreach ($items as $f => $label): ?>
        <a href="<?= h($f) ?>" <?= $page === $f ? 'class="active" aria-current="page"' : '' ?>><?= h($label) ?></a>
      <?php endforeach; ?>
    <?php endforeach; ?>
  <?php endif; ?>
  <div class="nav-group">Account</div>
  <a href="account.php" <?= $page === 'account.php' ? 'class="active" aria-current="page"' : '' ?>>Profile &amp; password</a>
</nav>
<?php endif; ?>
<main class="admin-main" id="dashboard-content" tabindex="-1">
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
<script src="<?= h(site_asset_url('assets/dashboard.js')) ?>"></script>
</body>
</html>
<?php
}
