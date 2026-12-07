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
$statuses = ['open', 'pending', 'closed', 'cancelled', 'ignored'];
$status = clean_str($_GET['status'] ?? '', 12);
$source = clean_str($_GET['source'] ?? '', 10);
$status = in_array($status, $statuses, true) ? $status : '';
$source = in_array($source, ['portal', 'copier'], true) ? $source : '';
$filters = array_filter(['status' => $status, 'source' => $source]);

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
    redirect('signals.php' . ($filters ? '?' . http_build_query($filters) : ''));
}

[$limit, $offset, $page] = pager(50);
$sql = 'SELECT s.*, p.name AS product_name FROM signals s JOIN products p ON p.id = s.product_id WHERE s.mentor_id = ?';
$params = [$mid];
if ($status !== '') {
    $sql .= ' AND s.status = ?';
    $params[] = $status;
}
if ($source !== '') {
    $sql .= ' AND s.source = ?';
    $params[] = $source;
}
$rows = db_all($sql . ' ORDER BY s.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
$fmt = function ($v) {
    return $v === null ? '—' : rtrim(rtrim((string) $v, '0'), '.');
};
admin_header('Signals', ['assets/records.css', 'assets/trade-composer.css']);
?>
<?php if (!$mentor['mod_signals']): ?><div class="alert alert-info">The Signals module is switched off in <a href="settings.php">Modules</a>, so students won't receive these.</div><?php endif; ?>
<?php if (!$products): ?>
  <div class="alert alert-info">Create a <a href="products.php">product / channel</a> first.</div>
<?php else: ?>
<details class="card admin-editor trade-composer" id="send-trade"<?= ($_GET['send'] ?? '') === '1' ? ' open' : '' ?>>
  <summary>Send a trade</summary>
  <form method="post" class="admin-editor-body trade-form" id="signalForm">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="post">
    <ol class="trade-progress" aria-label="Send a trade progress" role="list" hidden>
      <li><span aria-hidden="true">1</span> Trade</li>
      <li><span aria-hidden="true">2</span> Levels</li>
      <li><span aria-hidden="true">3</span> Review</li>
    </ol>

    <section class="trade-step" data-trade-step aria-labelledby="tradeBasics">
      <h2 id="tradeBasics" tabindex="-1">Choose the trade</h2>
      <p class="muted small">Choose who receives the signal, then enter the symbol and market direction.</p>
      <div class="trade-fields">
        <label>Channel
          <select name="product_id" required>
            <?php foreach ($products as $p): ?>
              <option value="<?= (int) $p['id'] ?>"<?= $p['lots_mode'] === 'student' ? ' data-student-lots' : '' ?><?= selected($mentor['default_product_id'], $p['id']) ?>><?= h($p['name']) ?></option>
            <?php endforeach; ?>
            <?php if (count($products) > 1): ?>
              <option value="all"<?= in_array('student', array_column($products, 'lots_mode'), true) ? ' data-student-lots' : '' ?>>All my channels (<?= count($products) ?>)</option>
            <?php endif; ?>
          </select>
        </label>
        <label>Symbol <input type="text" name="symbol" maxlength="40" required placeholder="XAUUSD" autocapitalize="characters"></label>
      </div>
      <fieldset class="trade-direction">
        <legend>Market direction</legend>
        <div class="trade-directions">
          <label><input type="radio" name="type" value="BUY" checked required> Buy</label>
          <label><input type="radio" name="type" value="SELL"> Sell</label>
        </div>
      </fieldset>
    </section>

    <section class="trade-step" data-trade-step aria-labelledby="tradeLevels">
      <h2 id="tradeLevels" tabindex="-1">Set your trade levels</h2>
      <p class="muted small">Add your entry price and lot size. Stop loss and take profit are optional.</p>
      <div class="trade-fields">
        <label>Entry price <input type="number" step="any" min="0" name="price" inputmode="decimal" required></label>
        <label>Lots <input type="number" step="0.01" min="0.01" name="lots" value="0.01" inputmode="decimal" required></label>
        <label>Stop loss <input type="number" step="any" min="0" name="sl" inputmode="decimal"></label>
        <label>Take profit <input type="number" step="any" min="0" name="tp" inputmode="decimal"></label>
        <label class="trade-wide">Private comment <span class="trade-optional">(optional)</span><input type="text" name="comment" maxlength="160"></label>
      </div>
    </section>

    <section class="trade-step" data-trade-step aria-labelledby="tradeReview" hidden>
      <h2 id="tradeReview" tabindex="-1">Review and send</h2>
      <div class="trade-review">
        <div class="trade-review-heading">
          <strong data-trade-review="symbol"></strong>
          <span class="badge" data-trade-review="type"></span>
          <span class="badge">Market order</span>
        </div>
        <p class="trade-review-channel" data-trade-review="channel"></p>
        <dl class="trade-review-levels">
          <div><dt>Entry price</dt><dd data-trade-review="price"></dd></div>
          <div><dt>Lots</dt><dd data-trade-review="lots"></dd></div>
          <div><dt>Stop loss</dt><dd data-trade-review="sl"></dd></div>
          <div><dt>Take profit</dt><dd data-trade-review="tp"></dd></div>
        </dl>
        <p class="small" data-trade-comment hidden><strong>Private comment</strong> <span data-trade-review="comment"></span></p>
      </div>
    </section>

    <div class="trade-send-note" id="tradeSendNote">
      <p><strong>Sending publishes immediately.</strong> Students’ apps match signals by channel name and open them as market orders.</p>
      <p data-trade-lots-note>Channels with student lot settings use those settings for trade volume.</p>
    </div>
    <div class="trade-buttons">
      <button class="btn" type="button" data-trade-back hidden>Back</button>
      <button class="btn btn-primary" type="button" data-trade-next hidden>Continue</button>
      <button class="btn btn-primary" type="submit" aria-describedby="tradeSendNote" data-confirm="Send this trade to every student on the selected channel(s)?">Send trade</button>
    </div>
  </form>
</details>
<?php endif; ?>
<section class="record-results" aria-labelledby="recent-signals">
  <div class="record-signal-toolbar">
    <h2 id="recent-signals">Recent signals</h2>
    <form method="get" class="record-signal-filters">
      <select name="status" aria-label="Signal status">
        <option value="">All statuses</option>
        <?php foreach ($statuses as $st): ?><option value="<?= h($st) ?>"<?= selected($status, $st) ?>><?= h(ucfirst($st)) ?></option><?php endforeach; ?>
      </select>
      <select name="source" aria-label="Signal source">
        <option value="">All sources</option>
        <option value="portal"<?= selected($source, 'portal') ?>>Portal</option>
        <option value="copier"<?= selected($source, 'copier') ?>>MT5 copier</option>
      </select>
      <button class="btn btn-sm" type="submit">Filter</button>
      <?php if ($filters): ?><a class="btn btn-sm" href="signals.php">Clear</a><?php endif; ?>
    </form>
  </div>
  <ul class="record-list" role="list">
    <?php foreach ($rows as $signal): ?>
      <li class="record-item record-signal">
        <div class="record-identity">
          <div class="record-signal-title">
            <h3><?= h($signal['symbol']) ?></h3>
            <span class="badge <?= $signal['type'] === 'BUY' ? 'ok' : 'bad' ?>">
              <?= h($signal['order_type'] ?: $signal['type']) ?>
            </span>
            <span class="badge <?= $signal['status'] === 'open' ? 'record-selected' : '' ?>"><?= h(ucfirst($signal['status'])) ?></span>
          </div>
          <strong class="record-signal-channel"><?= h($signal['product_name']) ?></strong>
          <div class="record-meta">
            <span><?= $signal['source'] === 'copier' ? 'MT5 #' . h($signal['mt5_ticket']) : 'Portal' ?></span>
            <time datetime="<?= h(str_replace(' ', 'T', $signal['created_at'])) ?>"><?= h($signal['created_at']) ?></time>
          </div>
          <?php if ($signal['status'] === 'closed'): ?>
            <span class="record-secondary">Closed<?= h($signal['closed_price'] !== null ? ' at ' . $fmt($signal['closed_price']) : '') ?><?= h($signal['closed_at'] ? ' · ' . substr($signal['closed_at'], 5, 11) : '') ?></span>
          <?php endif; ?>
          <?php if ($signal['comment'] && $signal['comment'] !== $signal['product_name']): ?>
            <span class="record-secondary"><?= h($signal['comment']) ?></span>
          <?php endif; ?>
        </div>
        <dl class="record-metrics record-signal-metrics">
          <div><dt>Entry price</dt><dd><?= h($fmt($signal['price'])) ?></dd></div>
          <div><dt>Stop loss</dt><dd><?= h($fmt($signal['sl'])) ?></dd></div>
          <div><dt>Take profit</dt><dd><?= h($fmt($signal['tp'])) ?></dd></div>
          <div><dt>Lots</dt><dd><?= h($signal['lots']) ?></dd></div>
        </dl>
        <div class="record-actions">
          <details class="record-more">
            <summary class="btn" aria-label="Actions for <?= h($signal['symbol']) ?>, <?= h($signal['product_name']) ?>">Actions</summary>
            <div class="record-menu record-signal-menu">
              <?php if ($signal['status'] === 'open'): ?>
                <form method="post" class="record-close-signal">
                  <?= csrf_field() ?>
                  <input type="hidden" name="action" value="close">
                  <input type="hidden" name="id" value="<?= (int) $signal['id'] ?>">
                  <label>Close price (optional)<input type="number" step="any" min="0" name="closed_price" inputmode="decimal"></label>
                  <button class="btn btn-sm" type="submit" data-confirm="Mark this signal closed?">Close signal</button>
                </form>
              <?php endif; ?>
              <form method="post">
                <?= csrf_field() ?>
                <input type="hidden" name="action" value="delete">
                <input type="hidden" name="id" value="<?= (int) $signal['id'] ?>">
                <button type="submit" class="record-danger" data-confirm="Delete this signal?">Delete signal</button>
              </form>
            </div>
          </details>
        </div>
      </li>
    <?php endforeach; ?>
    <?php if (!$rows): ?>
      <li class="record-empty muted"><?= $filters ? 'No signals match these filters.' : 'No signals yet.' ?></li>
    <?php endif; ?>
  </ul>
  <?= pager_links($page, count($rows), $limit, $filters) ?>
  <p class="record-signal-note muted small">Only <strong>open</strong> BUY/SELL signals are sent to students' apps. Closing a signal is informational. Students close their own trades.</p>
</section>
<script src="<?= h(site_asset_url('assets/record-actions.js')) ?>"></script>
<?php if ($products): ?><script src="<?= h(site_asset_url('assets/trade-composer.js')) ?>"></script><?php endif; ?>
<?php
admin_footer();
