<?php
/** Shared MentorApp assets and branding for the public site and dashboard. */

function site_asset_url(string $path): string
{
    $url = site_url($path);
    $file = dirname(__DIR__) . '/' . $path;
    $version = is_readable($file) ? hash_file('sha256', $file) : false;

    return $version === false ? $url : $url . '?v=' . substr($version, 0, 16);
}

function brand_favicons(): void
{
    $base = htmlspecialchars(site_url(), ENT_QUOTES, 'UTF-8');
    ?>
<link rel="icon" href="<?= $base ?>favicon.ico" sizes="16x16 32x32 48x48">
<link rel="icon" href="<?= $base ?>favicon-32.png" type="image/png" sizes="32x32">
<link rel="icon" href="<?= $base ?>favicon.svg" type="image/svg+xml" sizes="any">
<link rel="apple-touch-icon" href="<?= $base ?>apple-touch-icon.png" sizes="180x180">
<?php
}

function brand_logo(): void
{
    $base = htmlspecialchars(site_url('assets/brand/'), ENT_QUOTES, 'UTF-8');
    ?>
<picture>
  <source srcset="<?= $base ?>mentorapp-logo.svg" type="image/svg+xml">
  <img src="<?= $base ?>mentorapp-logo.png" alt="MentorApp" width="168" height="36">
</picture>
<?php
}
