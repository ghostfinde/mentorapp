<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

require_super();
$fields = [
    'play_store_url' => ['Play Store URL', 'url'],
    'apk_url' => ['Direct APK download URL (optional)', 'url'],
    'latest_version' => ['Latest app version name (e.g. 1.2.0)', 'text'],
    'latest_version_code' => ['Latest app version code', 'number'],
    'minimum_version_code' => ['Minimum supported version code (older = forced update)', 'number'],
    'release_notes' => ['Release notes', 'textarea'],
    'pricing_text' => ['Pricing text on the website', 'textarea'],
    'contact_email' => ['Public support email (site, legal pages, application notices)', 'email'],
    'telegram_url' => ['Telegram channel or contact URL (optional)', 'url'],
    'licence_price' => ['Price per licence key sold to mentors (ZAR)', 'money'],
    'scan_bundles' => ['Additional mentor scan bundles (one scans=price entry per line)', 'bundles'],
    'copier_stale_minutes' => ['MT5 copier: do not publish positions older than (minutes)', 'number'],
];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    foreach ($fields as $k => [$label, $type]) {
        $v = post_str($k, 2000);
        if ($type === 'url' && $v !== '' && !is_valid_url($v)) {
            flash('error', "$label must be a full https:// link.");
            continue;
        }
        if ($type === 'number') {
            $v = (string) max(0, (int) $v);
        }
        if ($type === 'money') {
            if (!is_numeric($v) || (float) $v < 5) {
                flash('error', "$label must be at least R5.");
                continue;
            }
            $v = number_format((float) $v, 2, '.', '');
        }
        if ($type === 'bundles' && scan_bundle_tiers($v) === null) {
            flash('error', 'Enter scan bundles as scans=price. Larger bundles must cost more overall and less per scan, up to ' . money(SCAN_BUNDLE_MAX_CENTS / 100) . '.');
            continue;
        }
        setting_set($k, $v);
    }
    flash('success', 'Platform settings saved.');
    redirect('super_settings.php');
}
admin_header('Platform settings');
?>
<form method="post" class="card">
  <?= csrf_field() ?>
  <?php foreach ($fields as $k => [$label, $type]): $v = setting_get($k, $type === 'bundles' ? DEFAULT_SCAN_BUNDLES : ''); ?>
    <label><?= h($label) ?>
      <?php if ($type === 'textarea' || $type === 'bundles'): ?><textarea name="<?= h($k) ?>" rows="3"><?= h($v) ?></textarea>
      <?php elseif ($type === 'money'): ?><input type="number" step="0.01" min="5" name="<?= h($k) ?>" value="<?= h($v) ?>">
      <?php else: ?><input type="<?= h($type) ?>" name="<?= h($k) ?>" value="<?= h($v) ?>"><?php endif; ?>
      <?php if ($type === 'bundles'): ?><span class="muted small">The <?= SCAN_BUNDLE_STARTER_SCANS ?>-scan starter at <?= money(SCAN_BUNDLE_STARTER_CENTS / 100) ?> is included automatically.</span><?php endif; ?>
    </label>
  <?php endforeach; ?>
  <button class="btn btn-primary" type="submit">Save</button>
</form>
<div class="card">
  <h2>Server configuration (read-only)</h2>
  <dl class="dl">
    <dt>Site URL</dt><dd><?= h(SITE_URL) ?></dd>
    <dt>PayFast mode</dt><dd><?= PAYFAST_SANDBOX ? '<span class="badge">SANDBOX</span> (all mentors)' : '<span class="badge ok">LIVE</span>' ?> · merchant <?= h(PAYFAST_MERCHANT_ID) ?> · passphrase <?= PAYFAST_PASSPHRASE !== '' ? 'set' : 'not set' ?></dd>
    <dt>ITN (notify) URL</dt><dd><code><?= h(site_url('api/payments/payfast_itn.php')) ?></code></dd>
    <dt>APP_KEY</dt><dd><?= strlen((string) APP_KEY) >= 32 ? 'set' : '<span class="badge bad">Not set</span>' ?></dd>
    <dt>Platform Gemini key</dt><dd><?= platform_gemini_key() !== null ? '<span class="badge ok">Configured</span>' : '<span class="badge bad">Not configured</span>' ?></dd>
    <dt>Default Gemini model</dt><dd><?= h(GEMINI_MODEL) ?> (fallback <?= h(GEMINI_FALLBACK_MODEL) ?>)</dd>
    <dt>PHP</dt><dd><?= h(PHP_VERSION) ?> · curl <?= function_exists('curl_init') ? 'yes' : '<b>missing</b>' ?> · openssl <?= function_exists('openssl_encrypt') ? 'yes' : '<b>missing</b>' ?> · fileinfo <?= class_exists('finfo') ? 'yes' : '<b>missing</b>' ?></dd>
    <dt>Uploads writable</dt><dd><?= is_writable(UPLOADS_DIR) ? 'yes' : '<span class="badge bad">no</span>' ?></dd>
  </dl>
  <p class="muted small">These come from api/config.local.php. Edit that file in cPanel File Manager to change them.</p>
</div>
<?php
admin_footer();
