<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$since30 = date('Y-m-d H:i:s', time() - 30 * 86400);
$today = date('Y-m-d 00:00:00');

$scanCredits = (int) $mentor['scan_credits'];
$licenceCredits = (int) $mentor['licence_credits'];
$lowScanPool = $scanCredits < max(50, (int) $mentor['free_scans'] * 10);
$hasChannel = (bool) db_val('SELECT 1 FROM products WHERE mentor_id = ? AND active = 1 LIMIT 1', [$mid]);
$paymentConfig = mentor_eft_config();
$checkoutReady = !empty($paymentConfig['payfast_enabled'])
    || (mentor_eft_installed() && mentor_eft_bank_ready($paymentConfig));

$activity = [
    [
        'area' => 'students',
        'heading' => 'Students',
        'href' => 'students.php',
        'link' => 'View students',
        'metrics' => [
            'Total students' => (int) db_val('SELECT COUNT(*) FROM students WHERE mentor_id = ?', [$mid]),
            'Active · 7 days' => (int) db_val('SELECT COUNT(*) FROM students WHERE mentor_id = ? AND last_seen > ?', [$mid, date('Y-m-d H:i:s', time() - 7 * 86400)]),
            'Active subscribers' => (int) db_val('SELECT COUNT(*) FROM students WHERE mentor_id = ? AND subscription_expires_at > ?', [$mid, now()]),
        ],
    ],
    [
        'area' => 'scanner',
        'heading' => 'AI scanner',
        'href' => 'scans.php',
        'link' => 'Scan log',
        'metrics' => [
            'Scans today' => (int) db_val('SELECT COUNT(*) FROM scan_logs WHERE mentor_id = ? AND success = 1 AND created_at >= ?', [$mid, $today]),
            'Scans · 30 days' => (int) db_val('SELECT COUNT(*) FROM scan_logs WHERE mentor_id = ? AND success = 1 AND created_at >= ?', [$mid, $since30]),
            'Failed · 30 days' => (int) db_val("SELECT COUNT(*) FROM scan_logs WHERE mentor_id = ? AND success = 0 AND error_code <> 'NO_BALANCE' AND created_at >= ?", [$mid, $since30]),
        ],
    ],
    [
        'area' => 'sales',
        'heading' => 'Sales',
        'href' => 'pack_orders.php',
        'link' => 'Mentor billing',
        'metrics' => [
            'Last 30 days' => money(db_val("SELECT COALESCE(SUM(amount),0) FROM payments WHERE mentor_id = ? AND status = 'COMPLETE' AND created_at >= ?", [$mid, $since30])),
        ],
    ],
];
$checklist = [
    ['Logo uploaded', !empty($mentor['logo_path']), 'branding.php'],
    ['Support WhatsApp or email set', !empty($mentor['support_whatsapp']) || !empty($mentor['support_email']), 'settings.php'],
    ['At least one scan pack', (bool) db_val('SELECT 1 FROM scan_packs WHERE mentor_id = ? AND active = 1 LIMIT 1', [$mid]), 'packs.php'],
    ['Scan pool funded (free scans & codes)', (int) $mentor['scan_credits'] > 0, 'billing.php'],
];
$setupDone = count(array_filter(array_column($checklist, 1)));
admin_header('Dashboard', ['assets/dashboard-overview.css']);
?>
<?php if ($mentor['status'] !== 'active'): ?>
  <div class="alert alert-error">This mentor is suspended: students cannot open the app with code <?= h($mentor['code']) ?>.</div>
<?php endif; ?>

<section class="overview-section" aria-labelledby="overview-activity">
  <h2 id="overview-activity">Activity</h2>
  <div class="overview-activity-grid">
    <?php foreach ($activity as $group): ?>
      <article class="overview-activity-card overview-activity-<?= h($group['area']) ?>">
        <div class="overview-activity-heading">
          <h3><?= h($group['heading']) ?></h3>
          <a href="<?= h($group['href']) ?>"><?= h($group['link']) ?></a>
        </div>
        <dl class="overview-metrics">
          <?php foreach ($group['metrics'] as $label => $value): ?>
            <div>
              <dt><?= h($label) ?></dt>
              <dd><?= h(is_int($value) ? number_format($value) : $value) ?></dd>
            </div>
          <?php endforeach; ?>
        </dl>
      </article>
    <?php endforeach; ?>
  </div>
</section>

<section class="overview-section" aria-labelledby="quick-access">
  <h2 id="quick-access">Quick access</h2>
  <div class="overview-actions">
    <article class="card overview-task">
      <h3>Signals</h3>
      <?php if (!$mentor['mod_signals']): ?>
        <p class="muted">Signals are switched off in your student app.</p>
      <?php elseif (!$hasChannel): ?>
        <p class="muted">Create a channel to start sending signals.</p>
      <?php else: ?>
        <p class="muted">Send a trade to your channels or manage recent signals.</p>
      <?php endif; ?>
      <div class="overview-buttons">
        <?php if (!$mentor['mod_signals']): ?>
          <a class="btn btn-primary" href="settings.php">Modules &amp; support</a>
        <?php elseif (!$hasChannel): ?>
          <a class="btn btn-primary" href="products.php">Set up a channel</a>
        <?php else: ?>
          <a class="btn btn-primary" href="signals.php?send=1#send-trade">Send a trade</a>
        <?php endif; ?>
        <a class="btn" href="signals.php">View signals</a>
      </div>
    </article>

    <article class="card overview-task">
      <h3>Purchases</h3>
      <dl class="overview-balances">
        <div><dt>Scan pool</dt><dd><?= number_format($scanCredits) ?></dd></div>
        <div><dt>Licence credits</dt><dd><?= number_format($licenceCredits) ?></dd></div>
      </dl>
      <?php if ($lowScanPool): ?>
        <p class="overview-pool-note"><?= $scanCredits <= 0
            ? 'Scan pool empty. Top up to offer free scans and create redeem codes.'
            : 'Your scan pool is running low.' ?></p>
      <?php endif; ?>
      <div class="overview-buttons">
        <?php if ($checkoutReady): ?>
          <a class="btn btn-primary" href="billing.php?buy=scans">Buy AI scans</a>
          <?php if ($hasChannel): ?><a class="btn" href="billing.php?buy=licences">Buy licence credits</a><?php endif; ?>
        <?php else: ?>
          <a class="btn btn-primary" href="billing.php">Billing &amp; credits</a>
        <?php endif; ?>
        <a class="btn" href="pack_orders.php?status=review">Review student payments</a>
        <a class="btn" href="billing.php#billing-purchases-title">Platform purchases</a>
      </div>
    </article>
  </div>
  <nav class="overview-shortcuts" aria-label="More dashboard shortcuts">
    <a class="btn" href="students.php">Students</a>
    <a class="btn" href="branding.php">Customize app</a>
    <a class="btn" href="messages.php">Messages</a>
    <a class="btn" href="share.php">Share app</a>
  </nav>
</section>

<div class="grid2 overview-setup">
  <details class="card admin-editor">
    <summary>Setup checklist <span class="overview-checklist-count"><?= $setupDone ?> of <?= count($checklist) ?> complete</span></summary>
    <div class="admin-editor-body">
      <ul class="checklist">
        <?php foreach ($checklist as [$label, $done, $href]): ?>
          <li class="<?= $done ? 'done' : '' ?>"><span aria-label="<?= $done ? 'Complete' : 'To do' ?>"><?= $done ? '&#10003;' : '&#9675;' ?></span> <a href="<?= h($href) ?>"><?= h($label) ?></a></li>
        <?php endforeach; ?>
      </ul>
    </div>
  </details>
  <section class="card overview-code" aria-labelledby="overview-mentor-code">
    <div>
      <h2 id="overview-mentor-code">Your mentor code</h2>
      <strong class="code-big"><?= h($mentor['code']) ?></strong>
    </div>
    <a class="btn" href="share.php">Share link &amp; QR code</a>
  </section>
</div>
<?php
admin_footer();
