<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

[$limit, $offset, $page] = pager(50);
$status = clean_str($_GET['status'] ?? '', 12);
$sql = 'SELECT p.*, u.email FROM payments p LEFT JOIN students s ON s.id = p.student_id LEFT JOIN users u ON u.id = s.user_id WHERE p.mentor_id = ?';
$params = [$mid];
if (in_array($status, ['PENDING', 'COMPLETE', 'FAILED', 'CANCELLED'], true)) {
    $sql .= ' AND p.status = ?';
    $params[] = $status;
}
$rows = db_all($sql . ' ORDER BY p.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
$totals = db_one("SELECT COUNT(*) n, COALESCE(SUM(amount),0) total FROM payments WHERE mentor_id = ? AND status = 'COMPLETE'", [$mid]);
$month = db_val("SELECT COALESCE(SUM(amount),0) FROM payments WHERE mentor_id = ? AND status = 'COMPLETE' AND created_at >= ?", [$mid, date('Y-m-01 00:00:00')]);
admin_header('PayFast payments');
?>
<p><a class="btn" href="pack_orders.php">&larr; Mentor billing</a></p>
<?php if (PAYFAST_SANDBOX): ?>
  <div class="alert alert-info">PayFast is in <strong>sandbox (test) mode</strong> for every mentor. No real money moves yet; test purchases use PayFast's sandbox.</div>
<?php endif; ?>
<div class="stats">
  <div class="stat"><div class="stat-v"><?= (int) $totals['n'] ?></div><div class="stat-l">Completed payments</div></div>
  <div class="stat"><div class="stat-v"><?= money($totals['total']) ?></div><div class="stat-l">All-time sales</div></div>
  <div class="stat"><div class="stat-v"><?= money($month) ?></div><div class="stat-l">This month</div></div>
</div>
<div class="card">
  <form method="get" class="row">
    <select name="status"><option value="">All statuses</option>
      <?php foreach (['COMPLETE', 'PENDING', 'FAILED', 'CANCELLED'] as $s): ?><option<?= selected($status, $s) ?>><?= $s ?></option><?php endforeach; ?>
    </select>
    <button class="btn btn-sm" type="submit">Filter</button>
  </form>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Reference</th><th>Student</th><th>Item</th><th>Amount</th><th>Status</th><th>PayFast id</th><th>Note</th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td class="small nowrap"><?= h($r['created_at']) ?></td><td><code class="small"><?= h($r['reference']) ?></code><?= $r['sandbox'] ? ' <span class="badge">test</span>' : '' ?></td>
        <td class="small"><a href="students.php?id=<?= (int) $r['student_id'] ?>"><?= h($r['email'] ?: '#' . $r['student_id']) ?></a></td>
        <td class="small"><?= h($r['item_name']) ?></td><td><?= money($r['amount']) ?></td>
        <td><span class="badge <?= $r['status'] === 'COMPLETE' ? 'ok' : ($r['status'] === 'PENDING' ? '' : 'bad') ?>"><?= h($r['status']) ?></span></td>
        <td class="small"><?= h($r['pf_payment_id']) ?></td><td class="small muted"><?= h($r['status'] !== 'COMPLETE' ? $r['itn_error'] : '') ?></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="8" class="muted">No payments yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit, array_filter(['status' => $status])) ?>
</div>
<?php
admin_footer();
