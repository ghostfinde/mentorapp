<?php
/** Super admin: every mentor's pools, mentor purchases, gifts/adjustments and the credit ledger. */
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$super = require_super();

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $mid = post_int('mentor_id');
    $kind = post_str('kind', 10);
    $delta = post_int('delta');
    $note = post_str('note', 255);
    $m = find_mentor($mid);
    if (!$m || !array_key_exists($kind, CREDIT_COLUMNS) || $delta === 0 || abs($delta) > 10000000 || $note === '') {
        flash('error', 'Choose a mentor and pool, enter a non-zero amount and a note.');
    } elseif (!mentor_credit_change($mid, $kind, $delta, $delta > 0 ? 'gift' : 'adjust', null, $note, (int) $super['id'])) {
        flash('error', 'That would make the pool negative.');
    } else {
        flash('success', ($delta > 0 ? 'Gifted ' : 'Removed ') . number_format(abs($delta)) . ($kind === 'scan' ? ' scans' : ' licence credits') . ' for ' . $m['code'] . '.');
    }
    redirect('super_credits.php' . ($mid ? '?mentor=' . $mid : ''));
}

$filter = (int) ($_GET['mentor'] ?? 0);
$mentors = db_all("SELECT m.id, m.code, m.app_name, m.scan_credits, m.licence_credits,
                          (SELECT COALESCE(SUM(amount),0) FROM mentor_purchases p WHERE p.mentor_id = m.id AND p.status = 'COMPLETE') AS bought,
                          (SELECT COALESCE(SUM(r.scans * GREATEST(r.max_uses - r.uses, 0)),0) FROM redeem_codes r WHERE r.mentor_id = m.id AND r.revoked = 0) AS outstanding
                   FROM mentors m ORDER BY m.code");
$pw = $filter > 0 ? ' WHERE mp.mentor_id = ' . $filter : '';
$purchases = db_all('SELECT mp.*, m.code FROM mentor_purchases mp JOIN mentors m ON m.id = mp.mentor_id' . $pw . ' ORDER BY mp.id DESC LIMIT 100');
$lw = $filter > 0 ? ' WHERE l.mentor_id = ' . $filter : '';
$ledger = db_all('SELECT l.*, m.code, a.email AS admin_email FROM mentor_credit_ledger l JOIN mentors m ON m.id = l.mentor_id LEFT JOIN admins a ON a.id = l.admin_id' . $lw . ' ORDER BY l.id DESC LIMIT 200');
$totals = db_one("SELECT COUNT(*) n, COALESCE(SUM(amount),0) total FROM mentor_purchases WHERE status = 'COMPLETE'");
admin_header('Credits & purchases');
?>
<div class="stats">
  <div class="stat"><div class="stat-v"><?= (int) $totals['n'] ?></div><div class="stat-l">Completed mentor purchases</div></div>
  <div class="stat"><div class="stat-v"><?= money($totals['total']) ?></div><div class="stat-l">Mentor purchase revenue</div></div>
  <div class="stat"><div class="stat-v"><?= money(licence_price()) ?></div><div class="stat-l">Licence price (<a href="super_settings.php">edit</a>)</div></div>
</div>
<div class="grid2">
  <div class="card">
    <h2>Mentor pools</h2>
    <div class="table-wrap"><table>
      <thead><tr><th>Mentor</th><th>Scan pool</th><th>In open codes</th><th>Licence credits</th><th>Bought</th></tr></thead>
      <tbody>
      <?php foreach ($mentors as $m): ?>
        <tr<?= $filter === (int) $m['id'] ? ' class="current"' : '' ?>><td><a href="?mentor=<?= (int) $m['id'] ?>"><code><?= h($m['code']) ?></code></a> <span class="small muted"><?= h($m['app_name']) ?></span></td>
          <td><?= number_format((int) $m['scan_credits']) ?></td><td class="muted"><?= number_format((int) $m['outstanding']) ?></td><td><?= (int) $m['licence_credits'] ?></td><td><?= money($m['bought']) ?></td></tr>
      <?php endforeach; ?>
      </tbody>
    </table></div>
    <?php if ($filter): ?><a class="btn btn-sm" href="super_credits.php">Show all mentors</a><?php endif; ?>
  </div>
  <form method="post" class="card">
    <?= csrf_field() ?>
    <h2>Gift or adjust credits</h2>
    <label>Mentor <select name="mentor_id"><?php foreach ($mentors as $m): ?><option value="<?= (int) $m['id'] ?>"<?= selected($filter, $m['id']) ?>><?= h($m['code'] . ' — ' . $m['app_name']) ?></option><?php endforeach; ?></select></label>
    <div class="row3">
      <label>Pool <select name="kind"><option value="scan">Scan pool</option><option value="licence">Licence credits</option></select></label>
      <label>Amount (+ gift / − remove) <input type="number" name="delta" required></label>
    </div>
    <label>Note (required) <input type="text" name="note" maxlength="255" required placeholder="Launch promo"></label>
    <button class="btn btn-primary" type="submit">Apply</button>
  </form>
</div>
<div class="card">
  <h2>Mentor purchases<?= $filter ? ' — filtered' : '' ?></h2>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Mentor</th><th>Reference</th><th>Item</th><th>Amount</th><th>Status</th><th>Note</th></tr></thead>
    <tbody>
    <?php foreach ($purchases as $p): ?>
      <tr><td class="small nowrap"><?= h($p['created_at']) ?></td><td><code><?= h($p['code']) ?></code></td><td><code class="small"><?= h($p['reference']) ?></code><?= $p['sandbox'] ? ' <span class="badge">test</span>' : '' ?></td>
        <td class="small"><?= h($p['item_name']) ?></td><td><?= money($p['amount']) ?></td>
        <td><span class="badge <?= $p['status'] === 'COMPLETE' ? 'ok' : ($p['status'] === 'PENDING' ? '' : 'bad') ?>"><?= h($p['status']) ?></span></td>
        <td class="small muted"><?= h($p['status'] !== 'COMPLETE' ? $p['itn_error'] : '') ?></td></tr>
    <?php endforeach; if (!$purchases): ?><tr><td colspan="7" class="muted">No purchases yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<div class="card">
  <h2>Credit ledger<?= $filter ? ' — filtered' : '' ?></h2>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Mentor</th><th>Pool</th><th>Change</th><th>Balance</th><th>Reason</th><th>Ref / note</th><th>By</th></tr></thead>
    <tbody>
    <?php foreach ($ledger as $l): ?>
      <tr><td class="small nowrap"><?= h($l['created_at']) ?></td><td><code><?= h($l['code']) ?></code></td><td><?= $l['kind'] === 'scan' ? 'Scans' : 'Licences' ?></td>
        <td class="<?= $l['delta'] < 0 ? 'neg' : 'pos' ?>"><?= $l['delta'] > 0 ? '+' : '' ?><?= number_format((int) $l['delta']) ?></td><td><?= number_format((int) $l['balance_after']) ?></td>
        <td><?= h($l['reason']) ?></td><td class="small"><?= h(trim($l['ref'] . ' ' . $l['note'])) ?></td><td class="small muted"><?= h($l['admin_email'] ?: 'system') ?></td></tr>
    <?php endforeach; if (!$ledger): ?><tr><td colspan="8" class="muted">No movements yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<?php
admin_footer();
