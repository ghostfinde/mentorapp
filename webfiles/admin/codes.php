<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

// CSV export (GET, read-only)
if (isset($_GET['export'])) {
    $batch = clean_str($_GET['batch'] ?? '', 40);
    $sql = 'SELECT code, scans, max_uses, uses, expires_at, revoked, batch, note, created_at FROM redeem_codes WHERE mentor_id = ?';
    $params = [$mid];
    if ($batch !== '') {
        $sql .= ' AND batch = ?';
        $params[] = $batch;
    }
    $rows = db_all($sql . ' ORDER BY id DESC', $params);
    header('Content-Type: text/csv; charset=utf-8');
    header('Content-Disposition: attachment; filename="redeem-codes-' . $mentor['code'] . ($batch !== '' ? '-' . preg_replace('/[^A-Za-z0-9_-]/', '', $batch) : '') . '.csv"');
    $out = fopen('php://output', 'w');
    fputcsv($out, ['code', 'scans', 'max_uses', 'uses', 'expires_at', 'revoked', 'batch', 'note', 'created_at']);
    foreach ($rows as $r) {
        // Prefix formula characters so spreadsheets don't execute them.
        $r = array_map(function ($v) {
            $v = (string) $v;
            return ($v !== '' && strpos('=+-@', $v[0]) !== false) ? "'" . $v : $v;
        }, $r);
        fputcsv($out, $r);
    }
    fclose($out);
    exit;
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'generate') {
        $count = max(1, min(500, post_int('count', 10)));
        $scans = max(1, min(10000, post_int('scans', 10)));
        $maxUses = max(1, min(100000, post_int('max_uses', 1)));
        $prefix = strtoupper(preg_replace('/[^A-Za-z0-9]/', '', post_str('prefix', 8)));
        $expires = post_str('expires_at', 10);
        $expiresAt = preg_match('/^\d{4}-\d{2}-\d{2}$/', $expires) ? $expires . ' 23:59:59' : null;
        $note = post_str('note', 160);
        $batch = date('Ymd-His');
        // Every code locks scans x uses from the scan pool up front.
        $cost = $count * $scans * $maxUses;
        $pdo = db();
        $pdo->beginTransaction();
        if (!mentor_credit_change($mid, 'scan', -$cost, 'codes', $batch, "$count codes x $scans scans x $maxUses uses", (int) current_admin()['id'])) {
            $pdo->rollBack();
            flash('error', 'Not enough scans in your pool: this batch needs ' . number_format($cost) . ' scans, you have ' . number_format(mentor_credits($mid)['scan']) . '. Buy a scan bundle on the Billing page.');
            redirect('codes.php');
        }
        $made = 0;
        for ($i = 0; $i < $count; $i++) {
            for ($try = 0; $try < 5; $try++) {
                $code = ($prefix !== '' ? $prefix . '-' : '') . random_code(4) . '-' . random_code(4);
                $n = db_exec('INSERT IGNORE INTO redeem_codes (mentor_id, code, scans, max_uses, expires_at, batch, note, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)',
                    [$mid, $code, $scans, $maxUses, $expiresAt, $batch, $note !== '' ? $note : null, now()]);
                if ($n === 1) {
                    $made++;
                    break;
                }
            }
        }
        if ($made < $count) {
            mentor_credit_change($mid, 'scan', ($count - $made) * $scans * $maxUses, 'codes_refund', $batch, 'Codes that could not be generated');
        }
        $pdo->commit();
        flash('success', "Generated $made codes worth $scans scans each (batch $batch). " . number_format($made * $scans * $maxUses) . ' scans were taken from your pool.');
        redirect('codes.php?batch=' . rawurlencode($batch));
    }

    /** Revokes codes (row-locked) and returns their unredeemed scans to the pool. */
    $revoke = function (array $ids) use ($mid): array {
        $pdo = db();
        $pdo->beginTransaction();
        $n = 0;
        $back = 0;
        foreach ($ids as $cid) {
            $rc = db_one('SELECT * FROM redeem_codes WHERE id = ? AND mentor_id = ? AND revoked = 0 FOR UPDATE', [$cid, $mid]);
            if (!$rc) {
                continue;
            }
            db_exec('UPDATE redeem_codes SET revoked = 1 WHERE id = ?', [$rc['id']]);
            $back += redeem_code_outstanding($rc);
            $n++;
        }
        if ($back > 0) {
            mentor_credit_change($mid, 'scan', $back, 'codes_revoked', null, "$n code(s) revoked", (int) current_admin()['id']);
        }
        $pdo->commit();
        return [$n, $back];
    };

    if ($action === 'revoke') {
        [$n, $back] = $revoke([post_int('id')]);
        flash('success', $n ? 'Code revoked. ' . number_format($back) . ' unredeemed scans returned to your pool.' : 'Nothing to revoke.');
    }
    if ($action === 'unrevoke') {
        $pdo = db();
        $pdo->beginTransaction();
        $rc = db_one('SELECT * FROM redeem_codes WHERE id = ? AND mentor_id = ? AND revoked = 1 FOR UPDATE', [post_int('id'), $mid]);
        $need = $rc ? redeem_code_outstanding($rc) : 0;
        if ($rc && mentor_credit_change($mid, 'scan', -$need, 'codes', $rc['code'], 'Code re-activated', (int) current_admin()['id'])) {
            db_exec('UPDATE redeem_codes SET revoked = 0 WHERE id = ?', [$rc['id']]);
            $pdo->commit();
            flash('success', 'Code re-activated (' . number_format($need) . ' scans taken from your pool).');
        } else {
            $pdo->rollBack();
            flash('error', 'Could not re-activate: not enough scans in your pool.');
        }
    }
    if ($action === 'revoke_batch') {
        $ids = array_map('intval', array_column(db_all('SELECT id FROM redeem_codes WHERE batch = ? AND mentor_id = ? AND revoked = 0', [post_str('batch', 40), $mid]), 'id'));
        [$n, $back] = $revoke($ids);
        flash('success', "$n codes revoked. " . number_format($back) . ' unredeemed scans returned to your pool.');
    }
    redirect('codes.php' . (isset($_POST['batch']) && $_POST['batch'] !== '' ? '?batch=' . rawurlencode(post_str('batch', 40)) : ''));
}

[$limit, $offset, $page] = pager(100);
$batch = clean_str($_GET['batch'] ?? '', 40);
$q = strtoupper(clean_str($_GET['q'] ?? '', 40));
$sql = 'SELECT * FROM redeem_codes WHERE mentor_id = ?';
$params = [$mid];
if ($batch !== '') {
    $sql .= ' AND batch = ?';
    $params[] = $batch;
}
if ($q !== '') {
    $sql .= ' AND code LIKE ?';
    $params[] = '%' . $q . '%';
}
$rows = db_all($sql . ' ORDER BY id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
$batches = db_all('SELECT batch, COUNT(*) n, SUM(uses) used, MAX(scans) scans FROM redeem_codes WHERE mentor_id = ? GROUP BY batch ORDER BY MAX(id) DESC LIMIT 30', [$mid]);
admin_header('Redeem codes');
$pool = mentor_credits($mid)['scan'];
?>
<div class="stats">
  <div class="stat"><div class="stat-v"><?= number_format($pool) ?></div><div class="stat-l">Scans in your pool</div></div>
  <div class="stat"><a class="btn btn-primary" href="billing.php">Buy scans for your pool</a></div>
</div>
<p class="muted small">Generating codes takes <em>codes &times; scans &times; uses</em> from your pool. Revoking a code returns its unredeemed scans. Expired codes are not refunded automatically — revoke them to get the scans back.</p>
<div class="grid2">
<details class="card admin-editor">
  <summary>Generate codes</summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="generate">
    <div class="row3">
      <label>How many codes <input type="number" name="count" min="1" max="500" value="10"></label>
      <label>Scans per code <input type="number" name="scans" min="1" value="10"></label>
      <label>Uses per code <input type="number" name="max_uses" min="1" value="1"></label>
    </div>
    <div class="row3">
      <label>Prefix (optional) <input type="text" name="prefix" maxlength="8" placeholder="VIP"></label>
      <label>Expires (optional) <input type="date" name="expires_at"></label>
      <label>Note <input type="text" name="note" maxlength="160" placeholder="Webinar 12 Dec"></label>
    </div>
    <p class="muted small">Each student can redeem a code once. "Uses per code" &gt; 1 makes one shareable code for a group.</p>
    <p>Cost: <strong id="codeCost">100</strong> scans from your pool of <?= number_format($pool) ?>.</p>
    <button class="btn btn-primary" type="submit">Generate</button>
  </form>
</details>
<div class="card">
  <h2>Batches</h2>
  <div class="table-wrap"><table>
    <thead><tr><th>Batch</th><th>Codes</th><th>Redeemed</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($batches as $b): ?>
      <tr><td><a href="?batch=<?= h(rawurlencode((string) $b['batch'])) ?>"><?= h($b['batch'] ?: '(none)') ?></a></td><td><?= (int) $b['n'] ?></td><td><?= (int) $b['used'] ?></td>
        <td><a class="btn btn-sm" href="?export=1&amp;batch=<?= h(rawurlencode((string) $b['batch'])) ?>">CSV</a></td></tr>
    <?php endforeach; ?>
    </tbody>
  </table></div>
  <a class="btn btn-sm" href="?export=1">Export all codes (CSV)</a>
</div>
</div>

<div class="card">
  <form method="get" class="row">
    <input type="text" name="q" placeholder="Search code" value="<?= h($q) ?>">
    <?php if ($batch !== ''): ?><input type="hidden" name="batch" value="<?= h($batch) ?>"><?php endif; ?>
    <button class="btn btn-sm" type="submit">Search</button>
    <?php if ($batch !== '' || $q !== ''): ?><a class="btn btn-sm" href="codes.php">Clear</a><?php endif; ?>
  </form>
  <?php if ($batch !== ''): ?>
    <div class="row">Batch <strong><?= h($batch) ?></strong>
    <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="revoke_batch"><input type="hidden" name="batch" value="<?= h($batch) ?>">
      <button class="btn btn-sm btn-danger" data-confirm="Revoke every code in this batch?">Revoke whole batch</button></form></div>
  <?php endif; ?>
  <div class="table-wrap"><table>
    <thead><tr><th>Code</th><th>Scans</th><th>Used</th><th>Expires</th><th>Status</th><th>Note</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r):
        $expired = $r['expires_at'] && strtotime($r['expires_at']) < time();
        $status = $r['revoked'] ? 'Revoked' : ($expired ? 'Expired' : ((int) $r['uses'] >= (int) $r['max_uses'] ? 'Used up' : 'Active')); ?>
      <tr>
        <td><code><?= h($r['code']) ?></code></td><td><?= (int) $r['scans'] ?></td><td><?= (int) $r['uses'] ?> / <?= (int) $r['max_uses'] ?></td>
        <td class="small"><?= h($r['expires_at'] ? substr($r['expires_at'], 0, 10) : '—') ?></td>
        <td><span class="badge <?= $status === 'Active' ? 'ok' : 'bad' ?>"><?= h($status) ?></span></td><td class="small muted"><?= h($r['note']) ?></td>
        <td><form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="id" value="<?= (int) $r['id'] ?>"><input type="hidden" name="batch" value="<?= h($batch) ?>">
          <?php if ($r['revoked']): ?><input type="hidden" name="action" value="unrevoke"><button class="btn btn-sm">Restore</button>
          <?php else: ?><input type="hidden" name="action" value="revoke"><button class="btn btn-sm btn-danger" data-confirm="Revoke this code?">Revoke</button><?php endif; ?>
        </form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="7" class="muted">No codes.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit, array_filter(['batch' => $batch, 'q' => $q])) ?>
</div>
<?php
admin_footer();
