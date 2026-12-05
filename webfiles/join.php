<?php
/** Student landing page for a mentor code: join.php?code=XXXX (also /join?code=XXXX). */
require_once __DIR__ . '/includes/site.php';

$code = normalise_mentor_code($_GET['code'] ?? '');
$m = $code !== '' ? find_mentor_by_code($code) : null;
$active = $m && $m['status'] === 'active';
$skin = $active && array_key_exists($m['skin'], SKINS) ? SKINS[$m['skin']] : SKINS['midnight'];
$accent = $active && is_hex_color($m['accent_color']) ? $m['accent_color'] : $skin['primary'];
$bg = $active && is_hex_color($m['background_color']) ? $m['background_color'] : $skin['background'];
$download = download_url();
// Opens the installed app when it handles the link; otherwise the store.
$playIntent = 'intent://join?code=' . rawurlencode($code) . '#Intent;scheme=mentorapp;package=com.mticon.mentorapp;S.browser_fallback_url=' . rawurlencode($download) . ';end';

site_header($active ? 'Join ' . $m['app_name'] : 'Join on MentorApp', $active ? 'Install the app and enter code ' . $code . ' to join ' . $m['app_name'] . '.' : '', ['accent' => $accent, 'bare' => true]);
?>
<main class="join" style="--accent:<?= e($accent) ?>;--join-bg:<?= e($bg) ?>;--join-card:<?= e($skin['card']) ?>">
  <div class="join-card">
    <?php if ($active): ?>
      <?php if ($m['logo_path']): ?><img class="join-logo" src="<?= e(upload_url($m['logo_path'])) ?>" alt="<?= e($m['app_name']) ?> logo"><?php endif; ?>
      <h1><?= e($m['app_name']) ?></h1>
      <?php if ($m['tagline']): ?><p class="lead"><?= e($m['tagline']) ?></p><?php endif; ?>
      <ol class="join-steps">
        <li>Install the MentorApp app.</li>
        <li>Open it and enter this mentor code:</li>
      </ol>
      <div class="code-big" id="code"><?= e($m['code']) ?></div>
      <button class="btn" type="button" data-copy="<?= e($m['code']) ?>">Copy code</button>
      <div class="cta">
        <a class="btn btn-primary btn-lg" href="<?= e($download) ?>" rel="noopener">Install the app</a>
        <a class="btn btn-lg" href="<?= e($playIntent) ?>">Open the app</a>
      </div>
      <p class="muted small">Trading carries risk. <?= e($m['app_name']) ?> provides education, not financial advice.</p>
    <?php elseif ($m): ?>
      <h1>This app is not active</h1>
      <p>The mentor code <strong><?= e($code) ?></strong> is currently not active. Please ask your mentor for a new code.</p>
    <?php else: ?>
      <h1>Join your mentor</h1>
      <?php if ($code !== ''): ?><p class="alert alert-error">We couldn't find the mentor code <strong><?= e($code) ?></strong>. Check it with your mentor.</p><?php endif; ?>
      <form method="get" action="join.php" class="row">
        <input type="text" name="code" maxlength="20" placeholder="Mentor code" required style="text-transform:uppercase">
        <button class="btn btn-primary" type="submit">Find</button>
      </form>
      <p class="mt"><a class="btn" href="<?= e($download) ?>">Download the app</a></p>
    <?php endif; ?>
    <p class="small"><a href="<?= e(site_url()) ?>">MentorApp</a> · <a href="<?= e(site_url('privacy.php')) ?>">Privacy</a> · <a href="<?= e(site_url('terms.php')) ?>">Terms</a></p>
  </div>
</main>
<script src="<?= e(site_asset_url('assets/app.js')) ?>"></script>
</body>
</html>
