<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$since30 = date('Y-m-d H:i:s', time() - 30 * 86400);
$today = date('Y-m-d 00:00:00');

$stats = [
    'Scan pool' => number_format((int) $mentor['scan_credits']),
    'Licence credits' => (int) $mentor['licence_credits'],
    'Students' => (int) db_val('SELECT COUNT(*) FROM students WHERE mentor_id = ?', [$mid]),
    'Active (7 days)' => (int) db_val('SELECT COUNT(*) FROM students WHERE mentor_id = ? AND last_seen > ?', [$mid, date('Y-m-d H:i:s', time() - 7 * 86400)]),
    'Scans today' => (int) db_val('SELECT COUNT(*) FROM scan_logs WHERE mentor_id = ? AND success = 1 AND created_at >= ?', [$mid, $today]),
    'Scans (30 days)' => (int) db_val('SELECT COUNT(*) FROM scan_logs WHERE mentor_id = ? AND success = 1 AND created_at >= ?', [$mid, $since30]),
    'Failed scans (30 days)' => (int) db_val("SELECT COUNT(*) FROM scan_logs WHERE mentor_id = ? AND success = 0 AND error_code <> 'NO_BALANCE' AND created_at >= ?", [$mid, $since30]),
    'Sales (30 days)' => money(db_val("SELECT COALESCE(SUM(amount),0) FROM payments WHERE mentor_id = ? AND status = 'COMPLETE' AND created_at >= ?", [$mid, $since30])),
    'Active subscribers' => (int) db_val('SELECT COUNT(*) FROM students WHERE mentor_id = ? AND subscription_expires_at > ?', [$mid, now()]),
];
$checklist = [
    ['Gemini API key connected', !empty($mentor['gemini_key_enc']), 'ai_key.php'],
    ['Logo uploaded', !empty($mentor['logo_path']), 'branding.php'],
    ['Support WhatsApp or email set', !empty($mentor['support_whatsapp']) || !empty($mentor['support_email']), 'settings.php'],
    ['At least one scan pack', (bool) db_val('SELECT 1 FROM scan_packs WHERE mentor_id = ? AND active = 1 LIMIT 1', [$mid]), 'packs.php'],
    ['Scan pool funded (free scans & codes)', (int) $mentor['scan_credits'] > 0, 'billing.php'],
];
admin_header('Dashboard');
?>
<?php if ($mentor['status'] !== 'active'): ?>
  <div class="alert alert-error">This mentor is suspended: students cannot open the app with code <?= h($mentor['code']) ?>.</div>
<?php endif; ?>
<?php if ((int) $mentor['scan_credits'] < max(50, (int) $mentor['free_scans'] * 10)): ?>
  <div class="alert alert-<?= (int) $mentor['scan_credits'] <= 0 ? 'error' : 'info' ?>">Your scan pool is <?= (int) $mentor['scan_credits'] <= 0 ? 'empty: new students get 0 free scans and you cannot create redeem codes' : 'running low (' . number_format((int) $mentor['scan_credits']) . ' scans)' ?>. <a href="billing.php">Buy AI scans</a></div>
<?php endif; ?>
<div class="stats">
  <?php foreach ($stats as $label => $v): ?>
    <div class="stat"><div class="stat-v"><?= h($v) ?></div><div class="stat-l"><?= h($label) ?></div></div>
  <?php endforeach; ?>
</div>
<div class="grid2">
  <div class="card">
    <h2>Setup checklist</h2>
    <ul class="checklist">
      <?php foreach ($checklist as [$label, $done, $href]): ?>
        <li class="<?= $done ? 'done' : '' ?>"><?= $done ? '&#10003;' : '&#9675;' ?> <a href="<?= h($href) ?>"><?= h($label) ?></a></li>
      <?php endforeach; ?>
    </ul>
  </div>
  <div class="card">
    <h2>Your mentor code</h2>
    <p class="code-big"><?= h($mentor['code']) ?></p>
    <p class="muted">Students install MentorApp and type this code. <a href="share.php">Share link &amp; QR code</a></p>
  </div>
</div>
<?php
admin_footer();
