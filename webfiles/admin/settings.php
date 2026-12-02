<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $wa = preg_replace('/[^0-9]/', '', post_str('support_whatsapp', 30));
    $email = post_str('support_email', 190);
    if ($email !== '' && !filter_var($email, FILTER_VALIDATE_EMAIL)) {
        flash('error', 'Support email is not valid.');
        redirect('settings.php');
    }
    $free = max(0, min(1000, post_int('free_scans', 5)));
    db_exec(
        'UPDATE mentors SET mod_scanner = ?, mod_bot = ?, mod_signals = ?, mod_education = ?, mod_news = ?, ai_tutor_enabled = ?,
                scanner_name = ?, support_whatsapp = ?, support_email = ?, disclaimer = ?, free_scans = ?, updated_at = ? WHERE id = ?',
        [
            post_bool('mod_scanner'), post_bool('mod_bot'), post_bool('mod_signals'), post_bool('mod_education'), post_bool('mod_news'), post_bool('ai_tutor_enabled'),
            post_str('scanner_name', 80) ?: 'AI Chart Scanner', $wa !== '' ? $wa : null, $email !== '' ? $email : null,
            post_str('disclaimer', 3000) ?: null, $free, now(), $mid,
        ]
    );
    flash('success', 'Settings saved.');
    redirect('settings.php');
}
admin_header('Modules & support');
$mods = ['mod_scanner' => 'AI Chart Scanner', 'mod_bot' => 'AI-Algo Bot', 'mod_signals' => 'Signals', 'mod_education' => 'Lessons / education', 'mod_news' => 'News'];
?>
<form method="post" class="card">
  <?= csrf_field() ?>
  <h2>Modules</h2>
  <p class="muted small">Switched-off modules are hidden in your students' app.</p>
  <div class="checks">
    <?php foreach ($mods as $col => $label): ?>
      <label class="inline"><input type="checkbox" name="<?= h($col) ?>" value="1"<?= checked($mentor[$col]) ?>> <?= h($label) ?></label>
    <?php endforeach; ?>
    <label class="inline"><input type="checkbox" name="ai_tutor_enabled" value="1"<?= checked($mentor['ai_tutor_enabled']) ?>> AI lesson tutor</label>
  </div>

  <h2>Scanner</h2>
  <label>Scanner name (shown in the app) <input type="text" name="scanner_name" maxlength="80" value="<?= h($mentor['scanner_name']) ?>"></label>
  <label>Free scans for every new student <input type="number" name="free_scans" min="0" max="1000" value="<?= (int) $mentor['free_scans'] ?>"></label>
  <p class="muted small">Free scans are granted once, the first time a device opens your app, and are paid from your <a href="billing.php">scan pool</a>
    (now <?= number_format((int) $mentor['scan_credits']) ?> scans). When the pool is empty new students get 0 free scans. Scan packs your students buy are paid to the platform and do not use your pool.</p>

  <h2>Support</h2>
  <label>WhatsApp number (international, e.g. 27821234567) <input type="text" name="support_whatsapp" maxlength="30" value="<?= h($mentor['support_whatsapp']) ?>"></label>
  <label>Support email (empty = students see the platform's <?= h(SUPPORT_EMAIL) ?>) <input type="email" name="support_email" maxlength="190" value="<?= h($mentor['support_email']) ?>" placeholder="<?= h(SUPPORT_EMAIL) ?>"></label>

  <h2>Disclaimer</h2>
  <label>Risk disclaimer shown in the app (leave empty for the default)
    <textarea name="disclaimer" rows="4" maxlength="3000"><?= h($mentor['disclaimer']) ?></textarea>
  </label>
  <p class="muted small">Default: <?= h(DEFAULT_DISCLAIMER) ?></p>
  <button class="btn btn-primary" type="submit">Save settings</button>
</form>
<?php
admin_footer();
