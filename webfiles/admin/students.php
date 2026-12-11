<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$admin = current_admin();

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $sid = post_int('student_id');
    $student = db_one('SELECT * FROM students WHERE id = ? AND mentor_id = ?', [$sid, $mid]);
    if (!$student) {
        flash('error', 'Student not found.');
        redirect('students.php');
    }
    $action = post_str('action', 20);
    if ($action === 'adjust') {
        $delta = post_int('delta');
        $note = post_str('note', 255);
        if ($delta === 0 || abs($delta) > 100000) {
            flash('error', 'Enter a number of scans to add (positive) or remove (negative).');
        } elseif ($note === '') {
            flash('error', 'Add a short note explaining the adjustment.');
        } else {
            if ($delta < 0) {
                $delta = -min(-$delta, (int) $student['balance']);
            }
            // Scans given to a student come out of the mentor's pool; scans taken away go back into it.
            $pdo = db();
            $pdo->beginTransaction();
            if ($delta !== 0 && !mentor_credit_change($mid, 'scan', -$delta, 'student_adjust', 'student:' . $sid, $note, (int) $admin['id'])) {
                $pdo->rollBack();
                flash('error', 'Not enough scans in your pool (' . number_format(mentor_credits($mid)['scan']) . '). Buy scans on the Billing page.');
                redirect('students.php?id=' . $sid);
            }
            if ($delta !== 0) {
                student_credit($student, $delta, 'admin', null, $note, (int) $admin['id']);
            }
            $pdo->commit();
            flash('success', 'Balance adjusted by ' . $delta . ' (your pool changed by ' . (-$delta) . ').');
        }
    } elseif ($action === 'sub_extend') {
        $days = post_int('days');
        if ($days > 0 && $days <= 3660) {
            student_extend_subscription($student, $days, post_str('type', 80) ?: 'Manual');
            ledger_add($mid, $sid, 0, 'admin', null, "Subscription +$days days", (int) $admin['id']);
            flash('success', "Subscription extended by $days days.");
        } else {
            flash('error', 'Enter the number of days.');
        }
    } elseif ($action === 'sub_end') {
        db_exec('UPDATE students SET subscription_expires_at = NULL, subscription_type = NULL WHERE id = ?', [$sid]);
        ledger_add($mid, $sid, 0, 'admin', null, 'Subscription ended', (int) $admin['id']);
        flash('success', 'Subscription ended.');
    }
    redirect('students.php?id=' . $sid);
}

$viewId = (int) ($_GET['id'] ?? 0);
if ($viewId > 0) {
    $s = db_one('SELECT s.*, u.name AS user_name, u.email AS user_email FROM students s LEFT JOIN users u ON u.id = s.user_id WHERE s.id = ? AND s.mentor_id = ?', [$viewId, $mid]);
    if (!$s) {
        redirect('students.php');
    }
    $ledger = db_all('SELECT * FROM scan_ledger WHERE student_id = ? ORDER BY id DESC LIMIT 100', [$viewId]);
    $sub = student_subscription($s);
    admin_header('Student #' . $viewId);
    ?>
    <div class="row">
      <a href="students.php">&larr; All students</a>
      <?php if ($s['user_id']): ?><a class="btn btn-sm" href="student_chat.php?student=<?= $viewId ?>">Chat with student</a><?php endif; ?>
    </div>
    <div class="grid2">
      <div class="card">
        <dl class="dl">
          <dt>Account</dt><dd><?= $s['user_email'] ? h($s['user_name'] . ' <' . $s['user_email'] . '>') : '<span class="muted">Not logged in (device only)</span>' ?></dd>
          <dt>Device</dt><dd><code class="small"><?= h($s['device_id']) ?></code></dd>
          <dt>Balance</dt><dd><strong><?= (int) $s['balance'] ?></strong> scans</dd>
          <dt>Used / bought</dt><dd><?= (int) $s['total_used'] ?> used · <?= (int) $s['total_purchased'] ?> bought · <?= (int) $s['free_granted'] ?> free</dd>
          <dt>Subscription</dt><dd><?= $sub ? h($sub['type'] . ' until ' . $sub['expires_at'] . ' (' . $sub['days_left'] . ' days)') : '<span class="muted">None</span>' ?></dd>
          <dt>First / last seen</dt><dd><?= h($s['first_seen']) ?> · <?= h($s['last_seen']) ?></dd>
          <dt>App version</dt><dd><?= h($s['app_version'] ?: '—') ?></dd>
        </dl>
      </div>
      <div class="card">
        <form method="post">
          <?= csrf_field() ?><input type="hidden" name="action" value="adjust"><input type="hidden" name="student_id" value="<?= $viewId ?>">
          <h3>Adjust scans</h3>
          <p class="muted small">Added scans are taken from your scan pool (<?= number_format((int) $mentor['scan_credits']) ?> left); removed scans go back to it.</p>
          <div class="row3">
            <label>Scans (+/-) <input type="number" name="delta" required></label>
            <label>Note <input type="text" name="note" maxlength="255" required placeholder="Refund for failed scan"></label>
          </div>
          <button class="btn btn-primary" type="submit">Apply</button>
        </form>
        <form method="post" class="mt">
          <?= csrf_field() ?><input type="hidden" name="action" value="sub_extend"><input type="hidden" name="student_id" value="<?= $viewId ?>">
          <h3>Subscription</h3>
          <div class="row3">
            <label>Add days <input type="number" name="days" min="1" required></label>
            <label>Plan name <input type="text" name="type" maxlength="80" placeholder="Monthly"></label>
          </div>
          <button class="btn" type="submit">Extend</button>
        </form>
        <?php if ($sub): ?>
        <form method="post" class="mt"><?= csrf_field() ?><input type="hidden" name="action" value="sub_end"><input type="hidden" name="student_id" value="<?= $viewId ?>">
          <button class="btn btn-danger" data-confirm="End this subscription now?">End subscription now</button></form>
        <?php endif; ?>
      </div>
    </div>
    <div class="card">
      <h2>Balance history</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>When</th><th>Change</th><th>Reason</th><th>Ref</th><th>Note</th></tr></thead>
        <tbody>
        <?php foreach ($ledger as $l): ?>
          <tr><td class="small"><?= h($l['created_at']) ?></td><td class="<?= $l['delta'] < 0 ? 'neg' : 'pos' ?>"><?= $l['delta'] > 0 ? '+' : '' ?><?= (int) $l['delta'] ?></td>
            <td><?= h($l['reason']) ?></td><td class="small"><?= h($l['ref']) ?></td><td class="small"><?= h($l['note']) ?></td></tr>
        <?php endforeach; ?>
        </tbody>
      </table></div>
    </div>
    <?php
    admin_footer();
    exit;
}

[$limit, $offset, $page] = pager(50);
$q = clean_str($_GET['q'] ?? '', 100);
$filter = clean_str($_GET['f'] ?? '', 10);
$sql = 'SELECT s.*, u.email AS user_email FROM students s LEFT JOIN users u ON u.id = s.user_id WHERE s.mentor_id = ?';
$params = [$mid];
if ($q !== '') {
    $sql .= ' AND (u.email LIKE ? OR u.name LIKE ? OR s.device_id LIKE ? OR s.id = ?)';
    array_push($params, "%$q%", "%$q%", "%$q%", (int) $q);
}
if ($filter === 'subs') {
    $sql .= ' AND s.subscription_expires_at > ?';
    $params[] = now();
} elseif ($filter === 'empty') {
    $sql .= ' AND s.balance = 0';
}
$rows = db_all($sql . ' ORDER BY s.last_seen DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
admin_header('Students');
?>
<div class="card">
  <form method="get" class="row">
    <input type="text" name="q" value="<?= h($q) ?>" placeholder="Email, name, device or #id">
    <select name="f"><option value="">All</option><option value="subs"<?= selected($filter, 'subs') ?>>Active subscribers</option><option value="empty"<?= selected($filter, 'empty') ?>>No scans left</option></select>
    <button class="btn btn-sm" type="submit">Filter</button>
  </form>
  <div class="table-wrap"><table>
    <thead><tr><th>#</th><th>Student</th><th>Balance</th><th>Used</th><th>Bought</th><th>Subscription</th><th>Last seen</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r):
        $active = $r['subscription_expires_at'] && strtotime($r['subscription_expires_at']) > time(); ?>
      <tr>
        <td><?= (int) $r['id'] ?></td>
        <td><?= $r['user_email'] ? h($r['user_email']) : '<span class="muted small">device …' . h(substr($r['device_id'], -8)) . '</span>' ?></td>
        <td><strong><?= (int) $r['balance'] ?></strong></td><td><?= (int) $r['total_used'] ?></td><td><?= (int) $r['total_purchased'] ?></td>
        <td class="small"><?= $active ? '<span class="badge ok">' . h($r['subscription_type']) . '</span> until ' . h(substr($r['subscription_expires_at'], 0, 10)) : '<span class="muted">—</span>' ?></td>
        <td class="small"><?= h($r['last_seen']) ?></td>
        <td><a class="btn btn-sm" href="?id=<?= (int) $r['id'] ?>">Manage</a></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="8" class="muted">No students yet. Share your code!</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit, array_filter(['q' => $q, 'f' => $filter])) ?>
</div>
<?php
admin_footer();
