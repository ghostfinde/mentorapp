<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'remove_logo' || $action === 'remove_splash') {
        $col = $action === 'remove_logo' ? 'logo_path' : 'splash_path';
        delete_upload($mentor[$col]);
        db_exec("UPDATE mentors SET $col = NULL, updated_at = ? WHERE id = ?", [now(), $mid]);
        flash('success', 'Image removed.');
        redirect('branding.php');
    }

    $appName = post_str('app_name', 80);
    $tagline = post_str('tagline', 160);
    $skin = post_str('skin', 20);
    $accent = post_str('accent_color', 9);
    $bg = post_str('background_color', 9);
    $useAccent = post_bool('use_accent');
    $useBg = post_bool('use_background');
    if ($appName === '') {
        flash('error', 'App name is required.');
        redirect('branding.php');
    }
    if (!array_key_exists($skin, SKINS)) {
        $skin = 'midnight';
    }
    $accent = ($useAccent && is_hex_color($accent)) ? strtoupper($accent) : null;
    $bg = ($useBg && is_hex_color($bg)) ? strtoupper($bg) : null;

    $logo = $mentor['logo_path'];
    $splash = $mentor['splash_path'];
    try {
        $newLogo = save_image_upload('logo', 'logos');
        if ($newLogo) {
            delete_upload($logo);
            $logo = $newLogo;
        }
        $newSplash = save_image_upload('splash', 'splash');
        if ($newSplash) {
            delete_upload($splash);
            $splash = $newSplash;
        }
    } catch (RuntimeException $e) {
        flash('error', $e->getMessage());
    }
    db_exec(
        'UPDATE mentors SET app_name = ?, tagline = ?, skin = ?, accent_color = ?, background_color = ?, logo_path = ?, splash_path = ?, updated_at = ? WHERE id = ?',
        [$appName, $tagline !== '' ? $tagline : null, $skin, $accent, $bg, $logo, $splash, now(), $mid]
    );
    flash('success', 'Branding saved. Students see it the next time the app refreshes its config.');
    redirect('branding.php');
}

$skinCur = array_key_exists($mentor['skin'], SKINS) ? $mentor['skin'] : 'midnight';
admin_header('Branding');
?>
<p class="muted">Home-screen layout (template, background effect, cards, fonts, tool order and labels) is on <a href="layout_style.php">Layout &amp; style</a>.</p>
<div class="grid2">
<form class="card" method="post" enctype="multipart/form-data" id="brandForm">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save">
  <label>App name <input type="text" name="app_name" maxlength="80" required value="<?= h($mentor['app_name']) ?>" data-preview="name"></label>
  <label>Tagline <input type="text" name="tagline" maxlength="160" value="<?= h($mentor['tagline']) ?>" data-preview="tagline"></label>

  <fieldset>
    <legend>Skin</legend>
    <div class="skins">
      <?php foreach (SKINS as $key => $s): ?>
        <label class="skin-opt">
          <input type="radio" name="skin" value="<?= h($key) ?>"<?= $key === $skinCur ? ' checked' : '' ?>
                 data-primary="<?= h($s['primary']) ?>" data-bg="<?= h($s['background']) ?>" data-card="<?= h($s['card']) ?>" data-text2="<?= h($s['text2']) ?>">
          <span class="skin-swatch" style="background:<?= h($s['background']) ?>;border-color:<?= h($s['primary']) ?>">
            <span style="background:<?= h($s['primary']) ?>"></span>
          </span>
          <?= h($s['name']) ?>
        </label>
      <?php endforeach; ?>
    </div>
  </fieldset>

  <div class="row">
    <label class="inline"><input type="checkbox" name="use_accent" value="1"<?= $mentor['accent_color'] ? ' checked' : '' ?>> Custom accent colour</label>
    <input type="color" name="accent_color" value="<?= h($mentor['accent_color'] ?: SKINS[$skinCur]['primary']) ?>">
  </div>
  <div class="row">
    <label class="inline"><input type="checkbox" name="use_background" value="1"<?= $mentor['background_color'] ? ' checked' : '' ?>> Custom background colour</label>
    <input type="color" name="background_color" value="<?= h($mentor['background_color'] ?: SKINS[$skinCur]['background']) ?>">
  </div>

  <label>Logo (square PNG/JPG, max <?= round(UPLOAD_MAX_BYTES / 1048576, 1) ?> MB) <input type="file" name="logo" accept="image/png,image/jpeg,image/webp"></label>
  <label>Splash image (portrait, optional) <input type="file" name="splash" accept="image/png,image/jpeg,image/webp"></label>
  <button class="btn btn-primary" type="submit">Save branding</button>
</form>

<div>
  <div class="card">
    <h2>Live preview</h2>
    <div class="phone" id="preview">
      <div class="phone-head">
        <?php if ($mentor['logo_path']): ?><img src="<?= h(upload_url($mentor['logo_path'])) ?>" alt="" class="phone-logo"><?php else: ?><div class="phone-logo ph"></div><?php endif; ?>
        <div>
          <div class="phone-name" data-out="name"><?= h($mentor['app_name']) ?></div>
          <div class="phone-tag" data-out="tagline"><?= h($mentor['tagline']) ?></div>
        </div>
      </div>
      <div class="phone-card"><div class="phone-title"><?= h($mentor['scanner_name']) ?></div><div class="phone-sub">Scan a chart with AI</div></div>
      <div class="phone-card"><div class="phone-title">Signals</div><div class="phone-sub">Live trade ideas</div></div>
      <div class="phone-btn">Scan chart</div>
    </div>
  </div>
  <div class="card">
    <h2>Current images</h2>
    <div class="row">
      <?php foreach (['logo_path' => 'remove_logo', 'splash_path' => 'remove_splash'] as $col => $act): ?>
        <div class="thumb">
          <?php if ($mentor[$col]): ?>
            <img src="<?= h(upload_url($mentor[$col])) ?>" alt="">
            <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="<?= h($act) ?>"><button class="btn btn-sm btn-danger" type="submit">Remove</button></form>
          <?php else: ?>
            <div class="muted small">No <?= $col === 'logo_path' ? 'logo' : 'splash' ?></div>
          <?php endif; ?>
        </div>
      <?php endforeach; ?>
    </div>
  </div>
</div>
</div>
<?php
admin_footer();
