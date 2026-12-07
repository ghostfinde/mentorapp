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
admin_header('Modules & support', ['assets/settings.css']);
$mods = [
    'mod_scanner' => 'AI Chart Scanner',
    'mod_bot' => 'AI-Algo Bot',
    'mod_signals' => 'Signals',
    'mod_education' => 'Lessons / education',
    'mod_news' => 'News',
    'ai_tutor_enabled' => 'AI lesson tutor',
];
?>
<form method="post" class="mentor-settings" id="mentor-settings">
  <?= csrf_field() ?>
  <fieldset class="settings-modules" aria-describedby="modules-help">
    <legend>Modules</legend>
    <p id="modules-help" class="settings-help">Choose what appears in your students’ app.</p>
    <div class="settings-module-grid">
      <?php foreach ($mods as $col => $label): ?>
        <label><input type="checkbox" name="<?= h($col) ?>" value="1"<?= checked($mentor[$col]) ?>> <?= h($label) ?></label>
      <?php endforeach; ?>
    </div>
  </fieldset>

  <div class="settings-sections">
    <details class="settings-section" open>
      <summary>Scanner</summary>
      <div class="settings-fields">
        <label for="scanner-name">Scanner name in the app
          <input id="scanner-name" type="text" name="scanner_name" maxlength="80" value="<?= h($mentor['scanner_name']) ?>">
        </label>
        <label for="free-scans">Free scans per new student
          <input id="free-scans" type="number" name="free_scans" min="0" max="1000" aria-describedby="scan-pool-help" value="<?= (int) $mentor['free_scans'] ?>">
        </label>
        <p id="scan-pool-help" class="settings-help">Your <a href="billing.php">scan pool</a> has <?= number_format((int) $mentor['scan_credits']) ?> scans. Free scans come from your pool on a device’s first visit. An empty pool grants zero scans. Student purchases go to the platform and leave your pool untouched.</p>
      </div>
    </details>

    <details class="settings-section" open>
      <summary>Support</summary>
      <div class="settings-fields">
        <label for="support-whatsapp">WhatsApp number
          <input id="support-whatsapp" type="tel" name="support_whatsapp" maxlength="30" autocomplete="tel" placeholder="27821234567" aria-describedby="whatsapp-help" value="<?= h($mentor['support_whatsapp']) ?>">
          <span id="whatsapp-help" class="settings-help">Use the international format.</span>
        </label>
        <label for="support-email">Support email
          <input id="support-email" type="email" name="support_email" maxlength="190" autocomplete="email" placeholder="<?= h(SUPPORT_EMAIL) ?>" aria-describedby="support-email-help" value="<?= h($mentor['support_email']) ?>">
          <span id="support-email-help" class="settings-help">Leave blank to use MentorApp support.</span>
        </label>
      </div>
    </details>

    <details class="settings-section settings-disclaimer" open>
      <summary>Disclaimer</summary>
      <div class="settings-fields">
        <label for="disclaimer">Risk disclaimer shown in the app
          <textarea id="disclaimer" name="disclaimer" rows="2" maxlength="3000" aria-describedby="disclaimer-help"><?= h($mentor['disclaimer']) ?></textarea>
        </label>
        <p id="disclaimer-help" class="settings-help">Leave blank to use the default.</p>
        <details class="settings-default">
          <summary>View default disclaimer</summary>
          <p class="settings-help"><?= h(DEFAULT_DISCLAIMER) ?></p>
        </details>
      </div>
    </details>
  </div>

  <div class="settings-actions">
    <button class="btn btn-primary" type="submit">Save settings</button>
  </div>
</form>
<script>
(() => {
  const form = document.getElementById('mentor-settings');
  const sections = form.querySelectorAll('.settings-section');
  const compact = window.matchMedia('(max-width: 720px)');
  const updateSections = () => {
    sections.forEach(section => {
      section.open = !compact.matches || section.contains(document.activeElement);
    });
  };

  updateSections();
  compact.addEventListener('change', updateSections);
  form.addEventListener('invalid', event => {
    const section = event.target.closest('.settings-section');
    if (section) section.open = true;
  }, true);
})();
</script>
<?php
admin_footer();
