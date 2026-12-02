<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$admin = current_admin();

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    if (post_str('action', 20) === 'refund') {
        $id = post_int('id');
        $log = db_one('SELECT * FROM scan_logs WHERE id = ? AND mentor_id = ? AND charged = 1 AND refunded = 0', [$id, $mid]);
        if ($log && $log['student_id']) {
            db_exec('UPDATE scan_logs SET refunded = 1 WHERE id = ? AND refunded = 0', [$id]);
            $student = db_one('SELECT * FROM students WHERE id = ?', [$log['student_id']]);
            if ($student) {
                student_credit($student, 1, 'refund', 'scan:' . $id, 'Refunded by mentor', (int) $admin['id']);
            }
            flash('success', 'Scan refunded to the student.');
        } else {
            flash('error', 'That scan cannot be refunded.');
        }
    }
    redirect('scans.php');
}

$since = date('Y-m-d 00:00:00', time() - 13 * 86400);
$daily = db_all("SELECT DATE(created_at) d, SUM(success = 1 AND charged = 1) ok, SUM(success = 0 AND (error_code IS NULL OR error_code <> 'NO_BALANCE')) failed,
                        SUM(COALESCE(total_tokens, 0)) tokens
                 FROM scan_logs WHERE mentor_id = ? AND created_at >= ? GROUP BY DATE(created_at) ORDER BY d", [$mid, $since]);
$byStrategy = db_all("SELECT strategy_key, COUNT(*) n FROM scan_logs WHERE mentor_id = ? AND success = 1 AND strategy_key IS NOT NULL AND created_at >= ? GROUP BY strategy_key ORDER BY n DESC", [$mid, date('Y-m-d H:i:s', time() - 30 * 86400)]);
$byError = db_all("SELECT error_code, COUNT(*) n FROM scan_logs WHERE mentor_id = ? AND success = 0 AND created_at >= ? GROUP BY error_code ORDER BY n DESC", [$mid, date('Y-m-d H:i:s', time() - 30 * 86400)]);
$max = 1;
foreach ($daily as $d) {
    $max = max($max, (int) $d['ok'] + (int) $d['failed']);
}

[$limit, $offset, $page] = pager(50);
$only = clean_str($_GET['only'] ?? '', 10);
$sql = 'SELECT * FROM scan_logs WHERE mentor_id = ?';
if ($only === 'failed') {
    $sql .= ' AND success = 0';
} elseif ($only === 'ok') {
    $sql .= ' AND success = 1';
}
$rows = db_all($sql . ' ORDER BY id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, [$mid]);
admin_header('Scan log & usage');
?>
<div class="grid2">
  <div class="card">
    <h2>Last 14 days</h2>
    <div class="bars">
      <?php foreach ($daily as $d): $t = (int) $d['ok'] + (int) $d['failed']; ?>
        <div class="bar" title="<?= h($d['d']) ?>: <?= (int) $d['ok'] ?> charged, <?= (int) $d['failed'] ?> failed">
          <div class="bar-fill" style="height:<?= round($t / $max * 100) ?>%"><div class="bar-bad" style="height:<?= $t ? round((int) $d['failed'] / $t * 100) : 0 ?>%"></div></div>
          <div class="bar-l"><?= h(substr($d['d'], 8, 2)) ?></div>
        </div>
      <?php endforeach; if (!$daily): ?><p class="muted">No scans yet.</p><?php endif; ?>
    </div>
    <p class="muted small">Blue = charged scans, red = failed (not charged). Tokens are reported by Gemini and billed to your key.</p>
  </div>
  <div class="card">
    <h2>30 days</h2>
    <h3>By strategy</h3>
    <ul class="plain"><?php foreach ($byStrategy as $s): ?><li><code><?= h($s['strategy_key']) ?></code> — <?= (int) $s['n'] ?></li><?php endforeach; ?></ul>
    <h3>Failures</h3>
    <ul class="plain"><?php foreach ($byError as $e): ?><li><code><?= h($e['error_code'] ?: 'unknown') ?></code> — <?= (int) $e['n'] ?></li><?php endforeach; if (!$byError): ?><li class="muted">None</li><?php endif; ?></ul>
  </div>
</div>
<div class="card">
  <div class="row">
    <a class="btn btn-sm<?= $only === '' ? ' btn-primary' : '' ?>" href="scans.php">All</a>
    <a class="btn btn-sm<?= $only === 'ok' ? ' btn-primary' : '' ?>" href="?only=ok">Successful</a>
    <a class="btn btn-sm<?= $only === 'failed' ? ' btn-primary' : '' ?>" href="?only=failed">Failed</a>
  </div>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Student</th><th>Source</th><th>Strategy</th><th>Symbol / TF</th><th>Model</th><th>Result</th><th>Tokens</th><th>ms</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td class="small nowrap"><?= h($r['created_at']) ?></td>
        <td><?php if ($r['student_id']): ?><a href="students.php?id=<?= (int) $r['student_id'] ?>">#<?= (int) $r['student_id'] ?></a><?php endif; ?></td>
        <td class="small"><?= h($r['source']) ?></td><td class="small"><?= h($r['strategy_key']) ?></td>
        <td class="small"><?= h($r['symbol']) ?> <?= h($r['timeframe']) ?></td><td class="small"><?= h($r['model']) ?></td>
        <td class="small"><?php if ($r['success']): ?><span class="badge ok"><?= $r['refunded'] ? 'Refunded' : 'Charged' ?></span>
          <?php else: ?><span class="badge bad" title="<?= h($r['error_message']) ?>"><?= h($r['error_code']) ?></span><?php endif; ?></td>
        <td class="small"><?= $r['total_tokens'] !== null ? (int) $r['total_tokens'] : '' ?></td>
        <td class="small"><?= $r['duration_ms'] !== null ? (int) $r['duration_ms'] : '' ?></td>
        <td><?php if ($r['charged'] && !$r['refunded']): ?>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="refund"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm" data-confirm="Give this scan back to the student?">Refund</button></form><?php endif; ?></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="10" class="muted">No scans yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit, array_filter(['only' => $only])) ?>
</div>
<?php
admin_footer();
