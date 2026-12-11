<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

require_super();
header('Cache-Control: no-store');

function gemini_key_from_submission($value): ?string
{
    if (!is_string($value) || strlen($value) > 8192) {
        return null;
    }

    $key = trim(strtr($value, [
        "\u{FEFF}" => '', "\u{200B}" => '', "\u{00A0}" => ' ',
        "\u{2018}" => "'", "\u{2019}" => "'", "\u{201C}" => '"', "\u{201D}" => '"',
    ]));
    $key = preg_replace('/\A(?:(?:export[ \t]+)?(?:GEMINI_API_KEY|GOOGLE_API_KEY)[ \t]*=|(?:x-goog-api-key|(?:(?:Gemini )?API )?key)[ \t]*:)\s*/i', '', $key);
    $key = preg_replace('/\A(["\x27\x60])(.+)\1;?\z/s', '$2', $key ?? '');
    $key = trim($key ?? '');

    // Keep the key opaque and allow only ASCII characters safe in an HTTP header.
    return preg_match('~\A[A-Za-z0-9._\~+/=-]{20,4096}\z~', $key) === 1 ? $key : null;
}

$canSaveGeminiKey = strlen((string) APP_KEY) >= 32
    && function_exists('openssl_encrypt') && function_exists('openssl_decrypt');

if ($_SERVER['REQUEST_METHOD'] === 'POST' && post('action') === 'save_gemini_key') {
    csrf_check();
    $submittedKey = post('gemini_api_key');
    unset($_POST['gemini_api_key']);
    $key = gemini_key_from_submission($submittedKey);
    unset($submittedKey);

    if (!$canSaveGeminiKey) {
        flash('error', 'Server encryption must be available before you can save a Gemini key.');
    } elseif ($key === null) {
        flash('error', 'Could not read that key. Use Copy API key in Google AI Studio and paste the full key here.');
    } else {
        $connection = null;
        try {
            $encrypted = encrypt_secret($key);
            $connection = db();
            $connection->beginTransaction();
            setting_set(PLATFORM_GEMINI_KEY_SETTING, $encrypted);
            $stored = db_val('SELECT v FROM platform_settings WHERE k = ?', [PLATFORM_GEMINI_KEY_SETTING]);
            if (!is_string($stored) || !hash_equals($encrypted, $stored)) {
                throw new RuntimeException('Gemini key storage could not be verified.');
            }
            $connection->commit();
            flash('success', 'Gemini key saved.');
        } catch (Throwable $e) {
            if ($connection !== null && $connection->inTransaction()) {
                $connection->rollBack();
            }
            error_log('Unable to save the platform Gemini API key.');
            flash('error', 'The Gemini key could not be saved. Please try again.');
        }
    }
    unset($key);
    redirect('super_settings.php');
}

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
    if (post('action') !== 'save_platform_settings') {
        flash('error', 'The settings were not saved. Use the save button for the section you edited.');
        redirect('super_settings.php');
    }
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
$geminiKeyManagedHere = platform_gemini_saved_key() !== null;
$geminiKeyConfigured = $geminiKeyManagedHere || platform_gemini_key() !== null;
admin_header('Platform settings');
?>
<form method="post" action="super_settings.php" class="card gemini-key-card" id="gemini" autocomplete="off" aria-labelledby="gemini-key-title">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save_gemini_key">
  <div class="gemini-key-heading">
    <h2 id="gemini-key-title">Platform Gemini API key</h2>
    <span class="badge <?= $geminiKeyConfigured ? 'ok' : 'bad' ?>">
      <?= $geminiKeyManagedHere ? 'Saved in CRM' : ($geminiKeyConfigured ? 'Set on server' : 'No key saved') ?>
    </span>
  </div>
  <p class="muted small" id="gemini-key-help">
    Paste your key from <a href="https://aistudio.google.com/apikey" target="_blank" rel="noopener noreferrer">Google AI Studio</a>.
    It stays hidden after saving and powers chart scans, AI Tutor and AI explanations.
  </p>
  <?php if (!$canSaveGeminiKey): ?>
    <p class="muted small">Configure the server encryption key to enable saving here.</p>
  <?php endif; ?>
  <div class="gemini-key-controls">
    <label for="gemini-api-key"><?= $geminiKeyManagedHere ? 'Replacement API key' : 'Gemini API key' ?></label>
    <input type="password" id="gemini-api-key" name="gemini_api_key" autocomplete="new-password"
           autocapitalize="none" spellcheck="false" required enterkeyhint="done"
           aria-describedby="gemini-key-help"<?= $canSaveGeminiKey ? '' : ' disabled' ?>>
    <button class="btn btn-primary gemini-key-save" type="submit"<?= $canSaveGeminiKey ? '' : ' disabled' ?>>Save Gemini key</button>
  </div>
</form>
<form method="post" action="super_settings.php" class="card" aria-labelledby="general-settings-title">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save_platform_settings">
  <h2 id="general-settings-title">General settings</h2>
  <?php foreach ($fields as $k => [$label, $type]): $v = setting_get($k, $type === 'bundles' ? DEFAULT_SCAN_BUNDLES : ''); ?>
    <label><?= h($label) ?>
      <?php if ($type === 'textarea' || $type === 'bundles'): ?><textarea name="<?= h($k) ?>" rows="3"><?= h($v) ?></textarea>
      <?php elseif ($type === 'money'): ?><input type="number" step="0.01" min="5" name="<?= h($k) ?>" value="<?= h($v) ?>">
      <?php else: ?><input type="<?= h($type) ?>" name="<?= h($k) ?>" value="<?= h($v) ?>"><?php endif; ?>
      <?php if ($type === 'bundles'): ?><span class="muted small">The <?= SCAN_BUNDLE_STARTER_SCANS ?>-scan starter at <?= money(SCAN_BUNDLE_STARTER_CENTS / 100) ?> is included automatically.</span><?php endif; ?>
    </label>
  <?php endforeach; ?>
  <button class="btn" type="submit">Save general settings</button>
</form>
<div class="card">
  <h2>Server configuration (read-only)</h2>
  <dl class="dl">
    <dt>Site URL</dt><dd><?= h(SITE_URL) ?></dd>
    <dt>PayFast mode</dt><dd><?= PAYFAST_SANDBOX ? '<span class="badge">SANDBOX</span> (all mentors)' : '<span class="badge ok">LIVE</span>' ?> · merchant <?= h(PAYFAST_MERCHANT_ID) ?> · passphrase <?= PAYFAST_PASSPHRASE !== '' ? 'set' : 'not set' ?></dd>
    <dt>ITN (notify) URL</dt><dd><code><?= h(site_url('api/payments/payfast_itn.php')) ?></code></dd>
    <dt>APP_KEY</dt><dd><?= strlen((string) APP_KEY) >= 32 ? 'set' : '<span class="badge bad">Not set</span>' ?></dd>
    <dt>Default Gemini model</dt><dd><?= h(GEMINI_MODEL) ?> (fallback <?= h(GEMINI_FALLBACK_MODEL) ?>)</dd>
    <dt>PHP</dt><dd><?= h(PHP_VERSION) ?> · curl <?= function_exists('curl_init') ? 'yes' : '<b>missing</b>' ?> · openssl <?= function_exists('openssl_encrypt') ? 'yes' : '<b>missing</b>' ?> · fileinfo <?= class_exists('finfo') ? 'yes' : '<b>missing</b>' ?></dd>
    <dt>Uploads writable</dt><dd><?= is_writable(UPLOADS_DIR) ? 'yes' : '<span class="badge bad">no</span>' ?></dd>
  </dl>
  <p class="muted small">These come from api/config.local.php. Edit that file in cPanel File Manager to change them.</p>
</div>
<?php
admin_footer();
