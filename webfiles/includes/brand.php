<?php
/** Shared MentorApp branding for the public site and dashboard. */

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
