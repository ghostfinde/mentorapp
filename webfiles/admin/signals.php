<?php
/**
 * Post market BUY/SELL signals to one or all products, list recent signals (portal + MT5 copier) with status,
 * mark closed, delete. The app executes every published signal as a MARKET order, so only BUY/SELL exist here;
 * pending orders only come from the MT5 copier and are published when they fill.
 */
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$products = db_all('SELECT id, name, lots_mode FROM products WHERE mentor_id = ? AND active = 1 ORDER BY name', [$mid]);

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'post') {
        $target = (string) post('product_id', '');
        $targets = [];
        foreach ($products as $p) {
            if ($target === 'all' || (int) $target === (int) $p['id']) {
                $targets[] = $p;
            }
        }
        $symbol = strtoupper(preg_replace('/[^A-Za-z0-9._#-]/', '', post_str('symbol', 40)));
        $type = post_str('type', 10);
        $price = post_float('price');
        $lots = post_float('lots', 0.01);
        if (!$targets || $symbol === '' || !in_array($type, ['BUY', 'SELL'], true) || $price <= 0 || $lots <= 0) {
            flash('error', 'Choose a channel and enter symbol, BUY or SELL, a price above 0 and lots.');
            redirect('signals.php');
        }
        $sl = is_numeric($_POST['sl'] ?? null) && (float) $_POST['sl'] > 0 ? (float) $_POST['sl'] : null;
        $tp = is_numeric($_POST['tp'] ?? null) && (float) $_POST['tp'] > 0 ? (float) $_POST['tp'] : null;
        if ($sl !== null && (($type === 'BUY' && $sl >= $price) || ($type === 'SELL' && $sl <= $price))) {
            flash('error', 'Stop loss is on the wrong side of the entry price.');
            redirect('signals.php');
        }
        if ($tp !== null && (($type === 'BUY' && $tp <= $price) || ($type === 'SELL' && $tp >= $price))) {
            flash('error', 'Take profit is on the wrong side of the entry price.');
            redirect('signals.php');
        }
        $comment = post_str('comment', 160);
        foreach ($targets as $i => $p) {
            $ticket = ((int) (microtime(true) * 1000) + $i) % 2000000000;
            db_exec("INSERT INTO signals (mentor_id, product_id, ticket, symbol, type, price, sl, tp, lots, comment, source, status, order_type, created_at, updated_at)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'portal', 'open', ?, ?, ?)",
                [$mid, $p['id'], $ticket, $symbol, $type, $price, $sl, $tp, round($lots, 2), $comment !== '' ? $comment : null, $type, now(), now()]);
        }
        flash('success', "$type $symbol @ $price posted to " . (count($targets) === 1 ? $targets[0]['name'] : count($targets) . ' channels') . ". Students' apps pick it up within seconds.");
        redirect('signals.php');
    }
    $id = post_int('id');
    $sig = db_one('SELECT * FROM signals WHERE id = ? AND mentor_id = ?', [$id, $mid]);
    if ($sig && $action === 'close') {
        $cp = post_float('closed_price');
        db_exec("UPDATE signals SET status = 'closed', closed_price = ?, closed_at = ?, updated_at = ? WHERE id = ?", [$cp > 0 ? $cp : null, now(), now(), $id]);
        flash('success', 'Signal marked closed. It is no longer published; students close their own trades.');
    }
    if ($sig && $action === 'delete') {
        db_exec('DELETE FROM signals WHERE id = ?', [$id]);
        flash('success', 'Signal deleted (apps that already received it keep their trade).');
    }
    redirect('signals.php' . (isset($_GET['status']) ? '?status=' . rawurlencode((string) $_GET['status']) : ''));
}

[$limit, $offset, $page] = pager(50);
$status = clean_str($_GET['status'] ?? '', 12);
$source = clean_str($_GET['source'] ?? '', 10);
$sql = 'SELECT s.*, p.name AS product_name FROM signals s JOIN products p ON p.id = s.product_id WHERE s.mentor_id = ?';
$params = [$mid];
if (in_array($status, ['pending', 'open', 'closed', 'cancelled', 'ignored'], true)) {
    $sql .= ' AND s.status = ?';
    $params[] = $status;
}
if (in_array($source, ['portal', 'copier'], true)) {
    $sql .= ' AND s.source = ?';
    $params[] = $source;
}
$rows = db_all($sql . ' ORDER BY s.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
$fmt = function ($v) {
    return $v === null ? '—' : rtrim(rtrim((string) $v, '0'), '.');
};
admin_header('Signals');
?>
<?php if (!$mentor['mod_signals']): ?><div class="alert alert-info">The Signals module is switched off in <a href="settings.php">Modules</a>, so students won't receive these.</div><?php endif; ?>
<?php if (!$products): ?>
  <div class="alert alert-info">Create a <a href="products.php">product / channel</a> first.</div>
<?php else: ?>
<details class="card admin-editor">
  <summary>Send a trade</summary>
  <form method="post" class="admin-editor-body" id="signalForm">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="post">
    <div class="row3">
      <label>Channel
        <select name="product_id">
          <?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($mentor['default_product_id'], $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?>
          <?php if (count($products) > 1): ?><option value="all">All my channels (<?= count($products) ?>)</option><?php endif; ?>
        </select>
      </label>
      <label>Symbol <input type="text" name="symbol" maxlength="40" required placeholder="XAUUSD"></label>
      <label>Direction (market order) <select name="type"><option>BUY</option><option>SELL</option></select></label>
    </div>
    <div class="row3">
      <label>Entry price <input type="number" step="any" min="0" name="price" required></label>
      <label>Stop loss <input type="number" step="any" min="0" name="sl"></label>
      <label>Take profit <input type="number" step="any" min="0" name="tp"></label>
    </div>
    <div class="row3">
      <label>Lots <input type="number" step="0.01" min="0.01" name="lots" value="0.01" required></label>
      <label>Comment (shown to you only) <input type="text" name="comment" maxlength="160"></label>
    </div>
    <p class="muted small">Students' apps open these immediately as <strong>market</strong> orders (pending orders are not supported by the app).
      Channels set to "students use their own lot settings" ignore the lots above. Students' apps match signals by channel name.</p>
    <button class="btn btn-primary" type="submit" data-confirm="Send this trade to every student on the selected channel(s)?">Send trade</button>
  </form>
</details>
<?php endif; ?>
<div class="card">
  <h2>Recent signals</h2>
  <form method="get" class="row">
    <select name="status"><option value="">All statuses</option><?php foreach (['open', 'pending', 'closed', 'cancelled', 'ignored'] as $st): ?><option<?= selected($status, $st) ?>><?= $st ?></option><?php endforeach; ?></select>
    <select name="source"><option value="">All sources</option><option value="portal"<?= selected($source, 'portal') ?>>Portal</option><option value="copier"<?= selected($source, 'copier') ?>>MT5 copier</option></select>
    <button class="btn btn-sm" type="submit">Filter</button>
  </form>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Channel</th><th>Source</th><th>Symbol</th><th>Type</th><th>Price</th><th>SL</th><th>TP</th><th>Lots</th><th>Status</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td class="small nowrap"><?= h($r['created_at']) ?></td><td class="small"><?= h($r['product_name']) ?></td>
        <td class="small"><?= $r['source'] === 'copier' ? 'MT5 #' . h($r['mt5_ticket']) : 'Portal' ?></td>
        <td><?= h($r['symbol']) ?></td>
        <td><span class="badge <?= $r['type'] === 'BUY' ? 'ok' : 'bad' ?>"><?= h($r['order_type'] && $r['order_type'] !== $r['type'] ? $r['order_type'] : $r['type']) ?></span></td>
        <td><?= h($fmt($r['price'])) ?></td><td><?= h($fmt($r['sl'])) ?></td><td><?= h($fmt($r['tp'])) ?></td><td><?= h($r['lots']) ?></td>
        <td class="small"><span class="badge <?= $r['status'] === 'open' ? 'ok' : ($r['status'] === 'pending' ? '' : 'bad') ?>"><?= h($r['status']) ?></span>
          <?php if ($r['status'] === 'closed'): ?><div class="muted"><?= h($r['closed_price'] !== null ? '@ ' . $fmt($r['closed_price']) . ' · ' : '') ?><?= h(substr((string) $r['closed_at'], 5, 11)) ?></div><?php endif; ?>
          <?php if ($r['comment']): ?><div class="muted"><?= h($r['comment']) ?></div><?php endif; ?></td>
        <td class="nowrap">
          <?php if ($r['status'] === 'open'): ?>
            <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="close"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
              <input type="number" step="any" min="0" name="closed_price" placeholder="close @" class="w-sm">
              <button class="btn btn-sm" data-confirm="Mark this signal closed?">Close</button></form>
          <?php endif; ?>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
            <button class="btn btn-sm btn-danger" data-confirm="Delete this signal?">Delete</button></form>
        </td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="11" class="muted">No signals yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit, array_filter(['status' => $status, 'source' => $source])) ?>
  <p class="muted small">Only <strong>open</strong> BUY/SELL signals are sent to students' apps. Closing is informational — the app does not close trades automatically.</p>
</div>
<?php
admin_footer();
