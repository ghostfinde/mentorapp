<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$layout = mentor_layout($mentor);
$savedDesign = $layout['design'];
$activeTab = ($_GET['tab'] ?? '') === 'layout' ? 'layout' : 'branding';
$brand = [
    'app_name' => $mentor['app_name'],
    'tagline' => $mentor['tagline'],
    'skin' => array_key_exists($mentor['skin'], SKINS) ? $mentor['skin'] : 'midnight',
    'accent_color' => is_hex_color($mentor['accent_color']) ? $mentor['accent_color'] : null,
    'background_color' => is_hex_color($mentor['background_color']) ? $mentor['background_color'] : null,
    'logo_url' => upload_url($mentor['logo_path']),
    'splash_url' => upload_url($mentor['splash_path']),
    'background_image_url' => upload_url(mentor_background_image_path($mentor)),
    'centre_image_url' => upload_url(mentor_centre_image_path($mentor)),
];
$remove = ['logo' => false, 'splash' => false, 'background_image' => false, 'centre_image' => false];
$error = '';
$errorField = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $activeTab = post_str('editor_tab', 10) === 'layout' ? 'layout' : 'branding';
    $saveLayout = $action === 'save' && array_key_exists('home_template', $_POST);
    if ($saveLayout) {
        $layout = layout_normalize($_POST + ['show_greeting' => false]);
        $remove['background_image'] = post_bool('remove_background_image');
        $remove['centre_image'] = post_bool('remove_centre_image');
    }
    if ($action === 'remove_logo' || $action === 'remove_splash') {
        $remove[substr($action, 7)] = true;
    } else {
        $brand['app_name'] = post_str('app_name', 80);
        $tagline = post_str('tagline', 160);
        $brand['tagline'] = $tagline !== '' ? $tagline : null;
        $skin = post_str('skin', 20);
        $brand['skin'] = array_key_exists($skin, SKINS) ? $skin : 'midnight';
        $accent = post_str('accent_color', 9);
        $background = post_str('background_color', 9);
        $brand['accent_color'] = post_bool('use_accent') && is_hex_color($accent) ? strtoupper($accent) : null;
        $brand['background_color'] = post_bool('use_background') && is_hex_color($background) ? strtoupper($background) : null;
        $remove['logo'] = post_bool('remove_logo');
        $remove['splash'] = post_bool('remove_splash');
    }

    $uploadFolders = ['logo' => 'logos', 'splash' => 'splash'];
    if ($saveLayout) {
        $uploadFolders['background_image'] = 'backgrounds';
        $uploadFolders['centre_image'] = 'centres';
    }
    $uploads = [];
    $status = 422;
    if ($brand['app_name'] === '') {
        $error = 'Enter an app name.';
        $errorField = 'name';
    } else {
        foreach ($uploadFolders as $field => $folder) {
            try {
                $uploads[$field] = save_image_upload($field, $folder);
            } catch (RuntimeException $e) {
                $error = $e->getMessage();
                $errorField = $field;
                break;
            }
        }
    }

    if ($error === '') {
        $pdo = db();
        try {
            $pdo->beginTransaction();
            $previous = db_one('SELECT logo_path, splash_path, layout_json FROM mentors WHERE id = ? FOR UPDATE', [$mid]);
            if (!$previous) {
                throw new RuntimeException('Mentor is no longer available.');
            }
            $logo = $uploads['logo'] ?? ($remove['logo'] ? null : $previous['logo_path']);
            $splash = $uploads['splash'] ?? ($remove['splash'] ? null : $previous['splash_path']);
            $previousBackground = mentor_background_image_path($previous);
            $backgroundImage = $previousBackground;
            $previousCentreImage = mentor_centre_image_path($previous);
            $centreImage = $previousCentreImage;
            $layoutJson = $previous['layout_json'];
            if ($saveLayout) {
                if (!array_key_exists('design', $_POST)) {
                    $layout['design'] = mentor_layout($previous)['design'];
                }
                $backgroundImage = $uploads['background_image'] ?? ($remove['background_image'] ? null : $previousBackground);
                if ($backgroundImage !== null) {
                    $layout['background_image_path'] = $backgroundImage;
                } elseif ($layout['background'] === 'image') {
                    $layout['background'] = 'landscape';
                }
                $centreImage = $uploads['centre_image'] ?? ($remove['centre_image'] ? null : $previousCentreImage);
                if ($centreImage !== null) {
                    $layout['centre_image_path'] = $centreImage;
                }
                $layoutJson = json_encode($layout, JSON_UNESCAPED_UNICODE);
            }
            db_exec(
                'UPDATE mentors SET app_name = ?, tagline = ?, skin = ?, accent_color = ?, background_color = ?, logo_path = ?, splash_path = ?, layout_json = ?, updated_at = ? WHERE id = ?',
                [$brand['app_name'], $brand['tagline'], $brand['skin'], $brand['accent_color'], $brand['background_color'], $logo, $splash, $layoutJson, now(), $mid]
            );
            $pdo->commit();
        } catch (RuntimeException $e) {
            if ($pdo->inTransaction()) {
                $pdo->rollBack();
            }
            error_log('Mentor app settings save failed: ' . $e->getCode());
            $status = 503;
            $error = 'We couldn’t save your app settings. Your draft is still here. Please try again.';
        }
    }

    if ($error !== '') {
        foreach ($uploads as $path) {
            delete_upload($path);
        }
        http_response_code($status);
    } else {
        if ($logo !== $previous['logo_path']) {
            delete_upload($previous['logo_path']);
        }
        if ($splash !== $previous['splash_path']) {
            delete_upload($previous['splash_path']);
        }
        if ($backgroundImage !== $previousBackground) {
            delete_upload($previousBackground);
        }
        $brand['logo_url'] = upload_url($logo);
        $brand['splash_url'] = upload_url($splash);
        $brand['background_image_url'] = upload_url($backgroundImage);
        $brand['centre_image_url'] = upload_url($centreImage);
        if ($centreImage !== $previousCentreImage) {
            delete_upload($previousCentreImage);
        }
    }

    if (($_SERVER['HTTP_ACCEPT'] ?? '') === 'application/json') {
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode($error === ''
            ? ['saved' => true, 'brand' => $brand, 'background' => $layout['background'], 'design' => $layout['design']]
            : ['saved' => false, 'error' => $error, 'field' => $errorField]);
        exit;
    }

    if ($error === '') {
        flash('success', 'App settings saved.');
        redirect('branding.php' . ($activeTab === 'layout' ? '?tab=layout' : ''));
    }
}

$skin = SKINS[$brand['skin']];
$smartPalette = ['name' => 'Smart', 'primary' => '#AC373D', 'background' => '#000000', 'card' => '#232322', 'text' => '#C5BFB7'];
$previewPalette = $layout['design'] === 'smart' ? $smartPalette : $skin + ['text' => $skin['text2']];
$accent = $brand['accent_color'] ?: $previewPalette['primary'];
$background = $brand['background_color'] ?: $previewPalette['background'];
$logoUrl = $remove['logo'] ? '' : ($brand['logo_url'] ?? '');
$splashUrl = $remove['splash'] ? '' : ($brand['splash_url'] ?? '');
$logoPlaceholder = site_url('favicon.svg');
$brandName = $brand['app_name'];
$channelName = $mentor['default_product_id']
    ? db_val('SELECT name FROM products WHERE id = ? AND mentor_id = ?', [$mentor['default_product_id'], $mid])
    : null;
$shortcuts = ['identity' => 'Name & logo', 'colours' => 'Colours', 'style' => 'App style', 'splash' => 'Splash screen'];
$maxUploadMb = round(UPLOAD_MAX_BYTES / 1048576, 1);
$initialField = ['background_image' => 'background', 'centre_image' => 'centre'][$errorField] ?? $errorField;
if ($initialField === '') {
    $panel = $_GET['panel'] ?? '';
    if ($activeTab === 'layout' && in_array($panel, ['background', 'centre'], true)) {
        $initialField = $panel;
    } elseif ($activeTab === 'branding' && $panel === 'style') {
        $initialField = 'style';
    }
}

admin_header('Customize app', ['assets/branding.css']);
?>
<form id="brandForm" class="branding-workspace" method="post" action="branding.php" enctype="multipart/form-data"
      data-mentor="<?= $mid ?>" data-active-tab="<?= h($activeTab) ?>" data-initial-field="<?= h($initialField) ?>" data-logo-placeholder="<?= h($logoPlaceholder) ?>"
      data-smart-palette="<?= h(json_encode($smartPalette)) ?>">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save">
  <input type="hidden" name="editor_tab" value="<?= h($activeTab) ?>">
  <nav class="customize-tabs" aria-label="App customization">
    <a href="branding.php" data-customize-tab="branding" aria-current="<?= $activeTab === 'branding' ? 'page' : 'false' ?>">Branding</a>
    <a href="branding.php?tab=layout" data-customize-tab="layout" aria-current="<?= $activeTab === 'layout' ? 'page' : 'false' ?>">Layout &amp; style</a>
  </nav>
  <nav class="branding-guide" aria-label="Branding controls" data-customize-guide="branding" hidden>
    <?php foreach ($shortcuts as $key => $label): ?>
      <button type="button" class="branding-shortcut" data-brand-edit="<?= h($key) ?>" aria-controls="branding-editor" aria-pressed="false"><?= h($label) ?></button>
    <?php endforeach; ?>
  </nav>
  <nav class="branding-guide" aria-label="Layout controls" data-customize-guide="layout" hidden>
    <button class="branding-shortcut" type="button" data-layout-edit="template" data-layout-group="home" aria-controls="branding-editor" aria-pressed="false">Home layout</button>
    <button class="branding-shortcut" type="button" data-layout-edit="background" data-layout-group="appearance" aria-controls="branding-editor" aria-pressed="false">Appearance</button>
    <button class="branding-shortcut" type="button" data-layout-edit="tools" data-layout-group="tools" aria-controls="branding-editor" aria-pressed="false">Tools</button>
    <button class="branding-shortcut" type="button" data-layout-edit="dock" data-layout-group="dock" aria-controls="branding-editor" aria-pressed="false">Dock</button>
  </nav>

  <div class="branding-layout">
    <section class="branding-preview" aria-label="App preview">
      <p class="branding-instruction">Tap any highlighted part of your app to edit it.</p>
      <div class="branding-screens" role="group" aria-label="Preview screen" data-brand-enhanced hidden>
        <button type="button" data-brand-screen="home" aria-pressed="true" aria-controls="brand-home">Student home</button>
        <?php if ((int) $mentor['mod_signals'] === 1): ?>
          <button type="button" data-brand-screen="channel" aria-pressed="false" aria-controls="brand-home">Active channel</button>
        <?php endif; ?>
        <button type="button" data-brand-screen="splash" aria-pressed="false" aria-controls="brand-splash">Splash screen</button>
      </div>

      <div class="branding-phone" data-brand-phone data-design="<?= h($layout['design'] ?? '') ?>" style="--phone-accent:<?= h($accent) ?>;--phone-bg:<?= h($background) ?>;--phone-card:<?= h($previewPalette['card']) ?>;--phone-text:<?= h($previewPalette['text']) ?>">
        <div class="branding-phone-status" aria-hidden="true"><span>9:41</span><span class="branding-camera"></span><span class="branding-battery"></span></div>
        <?php require __DIR__ . '/inc/student-phone.php'; ?>

        <div class="branding-phone-splash" id="brand-splash" data-brand-preview="splash" hidden>
          <button type="button" class="branding-hotspot branding-splash-edit" data-brand-edit="splash" aria-label="Edit splash screen" aria-controls="branding-editor" aria-pressed="false">
            <span class="branding-splash-fallback">
              <span class="branding-splash-orbit"><img data-brand-logo src="<?= h($logoUrl ?: $logoPlaceholder) ?>" alt=""></span>
              <strong data-brand-name><?= h($brand['app_name']) ?></strong>
              <small data-brand-tagline><?= h($brand['tagline'] ?? 'Learn. Scan. Trade with your mentor.') ?></small>
            </span>
            <img class="branding-splash-image" data-brand-splash <?= $splashUrl ? 'src="' . h($splashUrl) . '"' : 'hidden' ?> alt="">
            <span class="branding-edit-mark" aria-hidden="true">✎</span>
          </button>
        </div>
      </div>
      <fieldset class="branding-design-picker" data-design-picker data-saved-design="<?= h($savedDesign ?? '') ?>">
        <legend>Home design</legend>
        <div class="branding-design-choices">
          <?php foreach (HOME_DESIGNS as $key => $label): ?>
            <label class="branding-design-choice" data-design-choice="<?= h($key) ?>">
              <input type="radio" name="design" value="<?= h($key) ?>"<?= $key === $layout['design'] ? ' checked' : '' ?>>
              <span class="branding-design-thumbnail" data-mini-design="<?= h($key) ?>" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></span>
              <span><?= h($label) ?></span>
            </label>
          <?php endforeach; ?>
        </div>
        <p class="branding-design-status" role="status" data-design-status></p>
      </fieldset>
      <div data-design-actions></div>
    </section>

    <section class="branding-editor card" id="branding-editor" aria-labelledby="branding-editor-title">
      <h2 id="branding-editor-title" aria-live="polite">Branding settings</h2>
      <div class="branding-fields">
        <div id="branding-name" data-brand-field="name" data-brand-group="identity">
          <label for="branding-app-name">App name</label>
          <input type="text" id="branding-app-name" name="app_name" maxlength="80" required value="<?= h($brand['app_name']) ?>">
        </div>

        <div id="branding-logo" data-brand-field="logo" data-brand-group="identity">
          <label for="branding-logo-file">Logo image</label>
          <input type="file" id="branding-logo-file" name="logo" accept="image/png,image/jpeg,image/webp,image/gif" aria-describedby="branding-logo-help">
          <p class="muted small" id="branding-logo-help">Square image · up to <?= h($maxUploadMb) ?> MB</p>
          <label class="inline" data-brand-current="logo" <?= $brand['logo_url'] ? '' : 'hidden' ?>><input type="checkbox" name="remove_logo" value="1"<?= $remove['logo'] ? ' checked' : '' ?>> Remove current logo</label>
        </div>

        <?php foreach ([
            'accent' => ['accent', 'Buttons & accents', $accent],
            'background' => ['header', 'Header & background', $background],
        ] as $key => [$panel, $label, $value]): ?>
          <div data-brand-field="<?= h($panel) ?>" data-brand-group="colours" data-colour-control="<?= h($key) ?>">
            <label for="branding-<?= h($key) ?>-colour"><?= h($label) ?></label>
            <div class="branding-colour-row">
              <input type="color" id="branding-<?= h($key) ?>-colour" name="<?= h($key) ?>_color" value="<?= h($value) ?>">
              <input type="text" value="<?= h(strtoupper($value)) ?>" aria-label="<?= h($label) ?> hex code"
                     aria-describedby="branding-<?= h($key) ?>-hex-error" spellcheck="false" autocomplete="off"
                     data-colour-hex data-brand-enhanced hidden>
              <button type="button" class="btn btn-sm" data-colour-reset data-brand-enhanced hidden>Use skin colour</button>
            </div>
            <label class="inline" data-colour-fallback><input type="checkbox" name="use_<?= h($key) ?>" value="1"<?= $brand[$key . '_color'] ? ' checked' : '' ?>> Use custom colour</label>
            <p id="branding-<?= h($key) ?>-hex-error" class="branding-error" data-colour-error role="alert" hidden>Enter a hex colour like #2563EB.</p>
          </div>
        <?php endforeach; ?>

        <div data-brand-field="style" data-brand-group="style">
          <details class="branding-skin-presets">
            <summary>Skin presets <span data-selected-skin><?= h($skin['name']) ?></span></summary>
            <fieldset class="branding-skins" aria-label="Skin presets">
              <?php foreach (SKINS as $key => $option): ?>
                <label class="branding-skin">
                  <input type="radio" name="skin" value="<?= h($key) ?>"<?= $key === $brand['skin'] ? ' checked' : '' ?> data-name="<?= h($option['name']) ?>" data-primary="<?= h($option['primary']) ?>" data-background="<?= h($option['background']) ?>" data-card="<?= h($option['card']) ?>" data-text="<?= h($option['text2']) ?>">
                  <span class="branding-skin-swatch" aria-hidden="true" style="--swatch-bg:<?= h($option['background']) ?>;--swatch-accent:<?= h($option['primary']) ?>"></span>
                  <span><?= h($option['name']) ?></span>
                </label>
              <?php endforeach; ?>
            </fieldset>
          </details>
          <button class="btn btn-sm layout-edit-content" type="button" data-layout-edit="template" aria-pressed="false" aria-controls="branding-editor" data-brand-enhanced hidden>Edit home layout</button>
        </div>

        <div id="branding-splash" data-brand-field="splash" data-brand-group="splash">
          <label for="branding-tagline">Launch screen tagline</label>
          <input type="text" id="branding-tagline" name="tagline" maxlength="160" value="<?= h($brand['tagline']) ?>" aria-describedby="branding-tagline-help">
          <p class="muted small" id="branding-tagline-help">Shown on the default splash screen.</p>
          <label for="branding-splash-file">Splash image (optional)</label>
          <input type="file" id="branding-splash-file" name="splash" accept="image/png,image/jpeg,image/webp,image/gif" aria-describedby="branding-splash-help">
          <p class="muted small" id="branding-splash-help">Portrait image · up to <?= h($maxUploadMb) ?> MB</p>
          <label class="inline" data-brand-current="splash" <?= $brand['splash_url'] ? '' : 'hidden' ?>><input type="checkbox" name="remove_splash" value="1"<?= $remove['splash'] ? ' checked' : '' ?>> Remove current splash image</label>
        </div>
        <?php require __DIR__ . '/inc/customize-layout.php'; ?>
      </div>
      <p class="branding-error" data-brand-error role="alert"<?= $error ? '' : ' hidden' ?>><?= h($error) ?></p>
      <div data-editor-actions>
        <div class="branding-actions">
          <button class="btn btn-primary" type="submit">Save changes</button>
          <button class="btn" type="button" data-brand-next hidden>Next</button>
          <button class="btn" type="button" data-layout-reset data-confirm="Reset the layout draft to its defaults?" hidden>Reset layout</button>
        </div>
        <p class="branding-status" data-brand-status role="status"></p>
      </div>
    </section>
  </div>
  <script type="application/json" data-brand-saved><?= json_encode($brand, JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT) ?></script>
  <script type="application/json" data-layout-defaults><?= json_encode(layout_defaults(), JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT) ?></script>
</form>
<script src="<?= h(site_asset_url('assets/branding.js')) ?>" defer></script>
<script src="<?= h(site_asset_url('assets/layout-style.js')) ?>" defer></script>
<?php admin_footer(); ?>
