<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$super = require_super();

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $id = post_int('id');
    $m = $id > 0 ? find_mentor($id) : null;

    if ($action === 'manage' && $m) {
        $_SESSION['act_mentor_id'] = (int) $m['id'];
        flash('info', 'You are now managing ' . $m['app_name'] . ' (' . $m['code'] . ').');
        redirect('index.php');
    }
    if ($action === 'create') {
        $code = normalise_mentor_code(post_str('code', 20));
        $appName = post_str('app_name', 80);
        $name = post_str('contact_name', 120);
        $email = strtolower(post_str('contact_email', 190));
        if (strlen($code) < 3 || strlen($code) > 20) {
            flash('error', 'Mentor code must be 3-20 letters/numbers.');
        } elseif (find_mentor_by_code($code)) {
            flash('error', 'That mentor code is taken.');
        } elseif ($appName === '' || $name === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            flash('error', 'App name, contact name and a valid email are required.');
        } elseif (db_val('SELECT id FROM admins WHERE email = ?', [$email])) {
            flash('error', 'A dashboard login with that email already exists.');
        } else {
            $pdo = db();
            $pdo->beginTransaction();
            // support_email stays empty: the app then shows the platform support address until the mentor sets one.
            db_exec("INSERT INTO mentors (code, status, contact_name, contact_email, app_name, skin, free_scans, created_at, updated_at) VALUES (?, 'active', ?, ?, ?, ?, ?, ?, ?)",
                [$code, $name, $email, $appName, array_key_exists(post_str('skin', 20), SKINS) ? post_str('skin', 20) : 'midnight', max(0, post_int('free_scans', 5)), now(), now()]);
            $mid = db_insert_id();
            mentor_sync_builtin_strategies($mid);
            $temp = temp_password();
            db_exec("INSERT INTO admins (mentor_id, role, name, email, password_hash, must_change_password, status, created_at) VALUES (?, 'mentor', ?, ?, ?, 1, 'active', ?)",
                [$mid, $name, $email, password_hash($temp, PASSWORD_DEFAULT), now()]);
            $giftS = max(0, post_int('gift_scans'));
            $giftL = max(0, post_int('gift_licences'));
            if ($giftS > 0) {
                mentor_credit_change($mid, 'scan', $giftS, 'gift', null, 'Starter pool', (int) $super['id']);
            }
            if ($giftL > 0) {
                mentor_credit_change($mid, 'licence', $giftL, 'gift', null, 'Starter licence credits', (int) $super['id']);
            }
            $pdo->commit();
            $appId = post_int('application_id');
            if ($appId > 0) {
                db_exec("UPDATE mentor_applications SET status = 'approved' WHERE id = ?", [$appId]);
            }
            flash('success', "Mentor $code created. Dashboard login: $email / temporary password $temp (shown once - send it to the mentor securely; they must change it on first login).");
        }
        redirect('super_mentors.php');
    }
    if ($m && ($action === 'suspend' || $action === 'activate')) {
        db_exec('UPDATE mentors SET status = ?, updated_at = ? WHERE id = ?', [$action === 'suspend' ? 'suspended' : 'active', now(), $id]);
        flash('success', 'Mentor ' . $m['code'] . ($action === 'suspend' ? ' suspended.' : ' activated.'));
        redirect('super_mentors.php');
    }
    if ($m && $action === 'reset_password') {
        $adminRow = db_one("SELECT * FROM admins WHERE mentor_id = ? AND role = 'mentor' ORDER BY id LIMIT 1", [$id]);
        if ($adminRow) {
            $temp = temp_password();
            db_exec('UPDATE admins SET password_hash = ?, must_change_password = 1 WHERE id = ?', [password_hash($temp, PASSWORD_DEFAULT), $adminRow['id']]);
            flash('success', 'New temporary password for ' . $adminRow['email'] . ': ' . $temp . ' (shown once).');
        } else {
            flash('error', 'This mentor has no dashboard login.');
        }
        redirect('super_mentors.php');
    }
}

$mentors = db_all("SELECT m.*, (SELECT COUNT(*) FROM students s WHERE s.mentor_id = m.id) students,
                          (SELECT COUNT(*) FROM scan_logs l WHERE l.mentor_id = m.id AND l.success = 1 AND l.created_at >= ?) scans30,
                          (SELECT COALESCE(SUM(amount),0) FROM payments p WHERE p.mentor_id = m.id AND p.status = 'COMPLETE') sales,
                          (SELECT email FROM admins a WHERE a.mentor_id = m.id ORDER BY a.id LIMIT 1) login_email
                   FROM mentors m ORDER BY m.id DESC", [date('Y-m-d H:i:s', time() - 30 * 86400)]);
$platform = [
    'Mentors' => count($mentors),
    'Students' => (int) db_val('SELECT COUNT(*) FROM students'),
    'Accounts' => (int) db_val('SELECT COUNT(*) FROM users'),
    'Scans (30 days)' => (int) db_val('SELECT COUNT(*) FROM scan_logs WHERE success = 1 AND created_at >= ?', [date('Y-m-d H:i:s', time() - 30 * 86400)]),
    'Sales (all)' => money(db_val("SELECT COALESCE(SUM(amount),0) FROM payments WHERE status = 'COMPLETE'")),
    'New applications' => (int) db_val("SELECT COUNT(*) FROM mentor_applications WHERE status = 'new'"),
];
$prefill = null;
if (isset($_GET['from_application'])) {
    $prefill = db_one('SELECT * FROM mentor_applications WHERE id = ?', [(int) $_GET['from_application']]);
}
$act = (int) ($_SESSION['act_mentor_id'] ?? 0);
admin_header('Mentors', ['assets/records.css']);
?>
<div class="stats">
  <?php foreach ($platform as $l => $v): ?><div class="stat"><div class="stat-v"><?= h($v) ?></div><div class="stat-l"><?= h($l) ?></div></div><?php endforeach; ?>
</div>
<details class="card admin-editor"<?= $prefill ? ' open' : '' ?>>
  <summary>Create a mentor</summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="create">
    <input type="hidden" name="application_id" value="<?= (int) ($prefill['id'] ?? 0) ?>">
    <div class="row3">
      <label>Mentor code (students type this) <input type="text" name="code" maxlength="20" required pattern="[A-Za-z0-9]{3,20}" style="text-transform:uppercase"></label>
      <label>App name <input type="text" name="app_name" maxlength="80" required value="<?= h($prefill['business_name'] ?? '') ?>"></label>
      <label>Skin <select name="skin"><?php foreach (SKINS as $k => $s): ?><option value="<?= h($k) ?>"><?= h($s['name']) ?></option><?php endforeach; ?></select></label>
    </div>
    <div class="row3">
      <label>Contact name <input type="text" name="contact_name" maxlength="120" required value="<?= h($prefill['name'] ?? '') ?>"></label>
      <label>Contact / login email <input type="email" name="contact_email" maxlength="190" required value="<?= h($prefill['email'] ?? '') ?>"></label>
      <label>Free scans per student <input type="number" name="free_scans" min="0" value="5"></label>
    </div>
    <div class="row3">
      <label>Starter scan pool (gift) <input type="number" name="gift_scans" min="0" value="0"></label>
      <label>Starter licence credits (gift) <input type="number" name="gift_licences" min="0" value="0"></label>
    </div>
    <p class="muted small">A new mentor's students only get free scans while the mentor's scan pool has scans.</p>
    <button class="btn btn-primary" type="submit">Create mentor</button>
  </form>
</details>
<ul class="record-list" role="list" aria-label="Mentors">
  <?php foreach ($mentors as $mentorRow):
      $active = $mentorRow['status'] === 'active';
      $managing = $act === (int) $mentorRow['id'];
      $actions = [($active ? 'suspend' : 'activate') => ($active ? 'Suspend' : 'Activate'), 'reset_password' => 'Reset password'];
  ?>
    <li class="record-item<?= $managing ? ' record-current' : '' ?>">
      <div class="record-identity">
        <h2><?= h($mentorRow['app_name']) ?></h2>
        <div class="record-meta">
          <code><?= h($mentorRow['code']) ?></code>
          <span><?= h($mentorRow['login_email'] ?: 'No dashboard login') ?></span>
        </div>
        <div class="record-status">
          <span class="badge<?= $active ? ' ok' : ' bad' ?>"><?= h(ucfirst($mentorRow['status'])) ?></span>
          <span class="badge">AI key <?= $mentorRow['gemini_key_enc'] ? 'set' : 'missing' ?></span>
          <?php if ($managing): ?><span class="badge record-selected">Managing</span><?php endif; ?>
        </div>
      </div>

      <div class="record-actions">
        <form method="post">
          <?= csrf_field() ?>
          <input type="hidden" name="action" value="manage">
          <input type="hidden" name="id" value="<?= (int) $mentorRow['id'] ?>">
          <button class="btn btn-primary" type="submit" aria-label="Manage <?= h($mentorRow['app_name']) ?>">Manage</button>
        </form>
        <details class="record-more">
          <summary class="btn" aria-label="More actions for <?= h($mentorRow['app_name']) ?>">More</summary>
          <div class="record-menu">
            <?php foreach ($actions as $action => $label): ?>
              <form method="post">
                <?= csrf_field() ?>
                <input type="hidden" name="action" value="<?= h($action) ?>">
                <input type="hidden" name="id" value="<?= (int) $mentorRow['id'] ?>">
                <button type="submit"<?= $action === 'suspend' ? ' class="record-danger"' : '' ?> data-confirm="<?= h($label . ' ' . $mentorRow['code'] . '?') ?>"><?= h($label) ?></button>
              </form>
            <?php endforeach; ?>
          </div>
        </details>
      </div>

      <dl class="record-metrics record-mentor-metrics">
        <div><dt>Students</dt><dd><?= (int) $mentorRow['students'] ?></dd></div>
        <div><dt>Scans (30d)</dt><dd><?= (int) $mentorRow['scans30'] ?></dd></div>
        <div><dt>Sales</dt><dd><?= money($mentorRow['sales']) ?></dd></div>
        <div><dt>Scan pool</dt><dd><a href="super_credits.php?mentor=<?= (int) $mentorRow['id'] ?>"><?= number_format((int) $mentorRow['scan_credits']) ?></a></dd></div>
        <div><dt>Licence credits</dt><dd><?= (int) $mentorRow['licence_credits'] ?></dd></div>
      </dl>
    </li>
  <?php endforeach; ?>
  <?php if (!$mentors): ?><li class="record-empty muted">No mentors yet.</li><?php endif; ?>
</ul>
<script src="<?= h(site_asset_url('assets/record-actions.js')) ?>"></script>
<?php
admin_footer();
