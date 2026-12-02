<?php
/** Mentor billing: buy licence keys and scan bundles from the platform (PayFast, platform merchant). */
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$admin = current_admin();
$mid = (int) $mentor['id'];
$price = licence_price();
$bundles = scan_bundles();
$products = db_all('SELECT * FROM products WHERE mentor_id = ? AND active = 1 ORDER BY name', [$mid]);

// Back from PayFast
if (isset($_GET['cancel'])) {
    $ref = clean_str($_GET['cancel'], 40);
    db_exec("UPDATE mentor_purchases SET status = 'CANCELLED', updated_at = ? WHERE reference = ? AND mentor_id = ? AND status = 'PENDING' AND credited_at IS NULL", [now(), $ref, $mid]);
    flash('info', 'Payment cancelled. Nothing was charged.');
    redirect('billing.php');
}
$returned = null;
if (isset($_GET['ref'])) {
    $returned = db_one('SELECT * FROM mentor_purchases WHERE reference = ? AND mentor_id = ?', [clean_str($_GET['ref'], 40), $mid]);
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    if (!rate_limit_hit('mentor_buy', 'm' . $mid, 30, 3600)) {
        flash('error', 'Too many purchase attempts. Try again later.');
        redirect('billing.php');
    }
    $action = post_str('action', 20);
    $acct = payfast_platform_account();

    if ($action === 'buy_licences') {
        $qty = post_int('quantity', 1);
        $product = db_one('SELECT * FROM products WHERE id = ? AND mentor_id = ? AND active = 1', [post_int('product_id'), $mid]);
        $days = max(0, min(3660, post_int('expiry_days', $product ? (int) $product['default_expiry_days'] : 365)));
        $limit = max(1, min(100, post_int('device_limit', $product ? (int) $product['default_device_limit'] : 1)));
        if (!$product) {
            flash('error', 'Choose a product for the licence keys.');
            redirect('billing.php');
        }
        if ($qty < 1 || $qty > 100) {
            flash('error', 'Buy between 1 and 100 licence keys at a time.');
            redirect('billing.php');
        }
        $ref = mentor_purchase_reference($mid);
        db_exec(
            "INSERT INTO mentor_purchases (mentor_id, admin_id, reference, kind, product_id, quantity, unit_price, scans, amount, expiry_days, device_limit, item_name, status, sandbox, created_at, updated_at)
             VALUES (?, ?, ?, 'licences', ?, ?, ?, 0, ?, ?, ?, ?, 'PENDING', ?, ?, ?)",
            [$mid, $admin['id'], $ref, $product['id'], $qty, $price, round($qty * $price, 2), $days, $limit,
             substr($qty . ' x licence key - ' . $product['name'], 0, 100), $acct['sandbox'] ? 1 : 0, now(), now()]
        );
        redirect(site_url('pay/payfast.php?ref=' . rawurlencode($ref)));
    }

    if ($action === 'buy_scans') {
        $bid = post_int('bundle', -1);
        $bundle = null;
        foreach ($bundles as $b) {
            if ($b['id'] === $bid) {
                $bundle = $b;
            }
        }
        if (!$bundle) {
            flash('error', 'Choose a scan bundle.');
            redirect('billing.php');
        }
        $ref = mentor_purchase_reference($mid);
        db_exec(
            "INSERT INTO mentor_purchases (mentor_id, admin_id, reference, kind, product_id, quantity, unit_price, scans, amount, item_name, status, sandbox, created_at, updated_at)
             VALUES (?, ?, ?, 'scan_bundle', NULL, 1, ?, ?, ?, ?, 'PENDING', ?, ?, ?)",
            [$mid, $admin['id'], $ref, $bundle['price'], $bundle['scans'], $bundle['price'], number_format($bundle['scans']) . ' AI scans (scan pool)', $acct['sandbox'] ? 1 : 0, now(), now()]
        );
        redirect(site_url('pay/payfast.php?ref=' . rawurlencode($ref)));
    }
}

$credits = mentor_credits($mid);
$purchases = db_all('SELECT mp.*, p.name AS product_name FROM mentor_purchases mp LEFT JOIN products p ON p.id = mp.product_id WHERE mp.mentor_id = ? ORDER BY mp.id DESC LIMIT 50', [$mid]);
$ledger = db_all('SELECT * FROM mentor_credit_ledger WHERE mentor_id = ? ORDER BY id DESC LIMIT 50', [$mid]);
admin_header('Billing & credits');
?>
<?php if ($returned): ?>
  <?php if ($returned['status'] === 'COMPLETE'): ?>
    <div class="alert alert-success">Payment <?= h($returned['reference']) ?> confirmed. <?= $returned['kind'] === 'licences' ? 'Your licence keys are on the <a href="licenses.php?ref=' . h(rawurlencode($returned['reference'])) . '">Licences page</a>.' : number_format((int) $returned['scans']) . ' scans were added to your pool.' ?></div>
  <?php elseif ($returned['status'] === 'PENDING'): ?>
    <div class="alert alert-info">Thanks! Waiting for PayFast to confirm payment <?= h($returned['reference']) ?>. This usually takes a few seconds — <a href="billing.php?ref=<?= h(rawurlencode($returned['reference'])) ?>">refresh</a>.</div>
  <?php else: ?>
    <div class="alert alert-error">Payment <?= h($returned['reference']) ?> is <?= h(strtolower($returned['status'])) ?>.</div>
  <?php endif; ?>
<?php endif; ?>
<?php if (PAYFAST_SANDBOX): ?><div class="alert alert-info">PayFast is in <strong>sandbox (test) mode</strong>: purchases use PayFast's test environment.</div><?php endif; ?>

<div class="stats">
  <div class="stat"><div class="stat-v"><?= number_format($credits['scan']) ?></div><div class="stat-l">Scan pool (for redeem codes &amp; free scans)</div></div>
  <div class="stat"><div class="stat-v"><?= (int) $credits['licence'] ?></div><div class="stat-l">Licence credits (unissued keys)</div></div>
  <div class="stat"><div class="stat-v"><?= money($price) ?></div><div class="stat-l">Price per licence key</div></div>
</div>

<div class="grid2">
  <form method="post" class="card">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="buy_licences">
    <h2>Buy licence keys</h2>
    <?php if (!$products): ?>
      <p class="muted">Create a <a href="products.php">signal product</a> first — keys are issued for a product.</p>
    <?php else: ?>
      <label>Product <select name="product_id"><?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"><?= h($p['name']) ?></option><?php endforeach; ?></select></label>
      <div class="row3">
        <label>Quantity (1–100) <input type="number" name="quantity" min="1" max="100" value="10" required data-unit="<?= h($price) ?>" data-total="licTotal"></label>
        <label>Valid for (days, 0 = never expires) <input type="number" name="expiry_days" min="0" max="3660" value="<?= (int) ($products[0]['default_expiry_days'] ?? 365) ?>"></label>
        <label>Devices per key <input type="number" name="device_limit" min="1" max="100" value="<?= (int) ($products[0]['default_device_limit'] ?? 1) ?>"></label>
      </div>
      <p>Total: <strong id="licTotal"><?= money(10 * $price) ?></strong> <span class="muted small">(<?= money($price) ?> each)</span></p>
      <p class="muted small">The keys are generated as soon as PayFast confirms the payment and appear on the Licences page (unassigned — add the student's name/email there).</p>
      <button class="btn btn-primary" type="submit">Pay with PayFast</button>
    <?php endif; ?>
  </form>
  <form method="post" class="card">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="buy_scans">
    <h2>Buy AI scans for your pool</h2>
    <?php foreach ($bundles as $b): ?>
      <label class="inline bundle"><input type="radio" name="bundle" value="<?= (int) $b['id'] ?>"<?= $b['id'] === 0 ? ' checked' : '' ?>>
        <strong><?= number_format($b['scans']) ?> scans</strong> — <?= money($b['price']) ?> <span class="muted small">(<?= money($b['price'] / $b['scans']) ?>/scan)</span></label><br>
    <?php endforeach; if (!$bundles): ?><p class="muted">No scan bundles are on sale right now.</p><?php endif; ?>
    <p class="muted small mt">Your pool pays for redeem codes you hand out and for the free scans new students get. Scan packs that students buy in the app are separate and do not use your pool.</p>
    <?php if ($bundles): ?><button class="btn btn-primary" type="submit">Pay with PayFast</button><?php endif; ?>
  </form>
</div>

<div class="card">
  <h2>Purchases</h2>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Reference</th><th>Item</th><th>Amount</th><th>Status</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($purchases as $p): ?>
      <tr>
        <td class="small nowrap"><?= h($p['created_at']) ?></td><td><code class="small"><?= h($p['reference']) ?></code><?= $p['sandbox'] ? ' <span class="badge">test</span>' : '' ?></td>
        <td class="small"><?= h($p['item_name']) ?></td><td><?= money($p['amount']) ?></td>
        <td><span class="badge <?= $p['status'] === 'COMPLETE' ? 'ok' : ($p['status'] === 'PENDING' ? '' : 'bad') ?>"><?= h($p['status']) ?></span>
          <?php if ($p['status'] !== 'COMPLETE' && $p['itn_error']): ?><div class="small muted"><?= h($p['itn_error']) ?></div><?php endif; ?></td>
        <td class="nowrap"><?php if ($p['status'] === 'PENDING'): ?><a class="btn btn-sm" href="<?= h(site_url('pay/payfast.php?ref=' . rawurlencode($p['reference']))) ?>">Pay now</a><?php endif; ?>
          <?php if ($p['kind'] === 'licences' && $p['status'] === 'COMPLETE'): ?><a class="btn btn-sm" href="licenses.php?ref=<?= h(rawurlencode($p['reference'])) ?>">Keys</a><?php endif; ?></td>
      </tr>
    <?php endforeach; if (!$purchases): ?><tr><td colspan="6" class="muted">No purchases yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<div class="card">
  <h2>Credit history</h2>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Pool</th><th>Change</th><th>Balance</th><th>Reason</th><th>Ref / note</th></tr></thead>
    <tbody>
    <?php foreach ($ledger as $l): ?>
      <tr><td class="small nowrap"><?= h($l['created_at']) ?></td><td><?= $l['kind'] === 'scan' ? 'Scans' : 'Licences' ?></td>
        <td class="<?= $l['delta'] < 0 ? 'neg' : 'pos' ?>"><?= $l['delta'] > 0 ? '+' : '' ?><?= number_format((int) $l['delta']) ?></td><td><?= number_format((int) $l['balance_after']) ?></td>
        <td><?= h($l['reason']) ?></td><td class="small"><?= h(trim($l['ref'] . ' ' . $l['note'])) ?></td></tr>
    <?php endforeach; if (!$ledger): ?><tr><td colspan="6" class="muted">No credit movements yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <p class="muted small">Free scans for new students are recorded here as one "free_scans" row per student.</p>
</div>
<?php
admin_footer();
