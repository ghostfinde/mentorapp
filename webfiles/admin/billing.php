<?php
/** Mentor billing: buy licence keys and scan bundles from the platform. */
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/mentor_eft.php';

$mentor = require_mentor();
$admin = current_admin();
$mid = (int) $mentor['id'];
$price = licence_price();
$bundles = scan_bundles();
$scanSupport = filter_var(setting_get('contact_email', SUPPORT_EMAIL), FILTER_VALIDATE_EMAIL) ?: SUPPORT_EMAIL;
$products = db_all('SELECT * FROM products WHERE mentor_id = ? AND active = 1 ORDER BY name', [$mid]);
$config = mentor_eft_config();
$eftInstalled = mentor_eft_installed();
$eftEnabled = $eftInstalled && mentor_eft_bank_ready($config);
$payfastEnabled = !empty($config['payfast_enabled']);

if (isset($_GET['cancel'])) {
    $ref = clean_str($_GET['cancel'], 40);
    if (strpos($ref, 'MP-') === 0) {
        db_exec("UPDATE mentor_purchases SET status = 'CANCELLED', updated_at = ? WHERE reference = ? AND mentor_id = ? AND status = 'PENDING' AND credited_at IS NULL", [now(), $ref, $mid]);
        flash('info', 'PayFast checkout cancelled.');
    }
    redirect('billing.php');
}

$reference = clean_str($_GET['ref'] ?? '', 40);
$returned = $reference === '' ? null : db_one(
    'SELECT * FROM mentor_purchases WHERE reference = ? AND mentor_id = ?', [$reference, $mid]
);
$eftOrder = $returned && $eftInstalled && strpos($reference, 'EFT-') === 0 ? db_one(
    'SELECT bank_details, proof_uploaded_at, review_note FROM mentor_eft_payments WHERE purchase_id = ?', [$returned['id']]
) : null;

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'eft_proof') {
        $ref = post_str('reference', 40);
        $return = 'billing.php?ref=' . rawurlencode($ref);
        if (!$eftInstalled || !rate_limit_hit('mentor_eft_proof', 'm' . $mid, 15, 3600)) {
            flash('error', 'Proof uploads are unavailable right now. Try again later.');
            redirect($return . '&proof=1');
        }
        try {
            $proof = mentor_eft_proof($_FILES['proof'] ?? []);
            if (mentor_eft_save_proof($mid, $ref, $proof)) {
                redirect($return);
            }
            flash('error', 'This transfer is closed or unavailable.');
        } catch (DomainException $e) {
            flash('error', $e->getMessage());
        } catch (Throwable $e) {
            error_log('Mentor EFT proof upload failed: ' . $e->getCode());
            flash('error', 'The proof could not be saved. Please try again.');
        }
        redirect($return . '&proof=1');
    }

    $buyReturn = match ($action) {
        'buy_licences' => 'billing.php?buy=licences',
        'buy_scans' => 'billing.php?buy=scans',
        default => 'billing.php',
    };
    if (!rate_limit_hit('mentor_buy', 'm' . $mid, 30, 3600)) {
        flash('error', 'Too many purchase attempts. Try again later.');
        redirect($buyReturn);
    }
    $method = post_str('method', 10) ?: ($eftEnabled ? 'eft' : 'payfast');
    $eft = $method === 'eft';
    if (($eft && !$eftEnabled) || (!$eft && ($method !== 'payfast' || !$payfastEnabled))) {
        flash('error', 'This payment option is unavailable.');
        redirect($buyReturn);
    }

    $productId = $days = null;
    $qty = 1;
    $scans = 0;
    if ($action === 'buy_licences') {
        $qty = post_int('quantity', 1);
        $product = db_one('SELECT * FROM products WHERE id = ? AND mentor_id = ? AND active = 1', [post_int('product_id'), $mid]);
        if (!$product) {
            flash('error', 'Choose a product for the licence keys.');
            redirect($buyReturn);
        }
        if ($qty < 1 || $qty > 100) {
            flash('error', 'Buy between 1 and 100 licence keys at a time.');
            redirect($buyReturn);
        }
        $kind = 'licences';
        $productId = $product['id'];
        $days = max(0, min(3660, post_int('expiry_days', (int) $product['default_expiry_days'])));
        $unitPrice = $price;
        $item = clean_str($qty . ' x licence key - ' . $product['name'], 100);
    } elseif ($action === 'buy_scans') {
        $choice = post_str('bundle', 20);
        if ($choice === 'custom') {
            $scans = filter_var(post('custom_scans', ''), FILTER_VALIDATE_INT);
            if ($scans === false || $scans < SCAN_BUNDLE_STARTER_SCANS) {
                flash('error', 'Enter a whole number of scans, starting from ' . SCAN_BUNDLE_STARTER_SCANS . '.');
                redirect($buyReturn . '&custom_scans=' . SCAN_BUNDLE_STARTER_SCANS);
            }
            $cents = scan_bundle_quote($scans, $bundles);
            if ($cents === null) {
                flash('error', 'Contact support for a scan order over ' . money(SCAN_BUNDLE_MAX_CENTS / 100) . '.');
                redirect($buyReturn . '&custom_scans=' . $scans);
            }
        } else {
            $bundle = $bundles[$choice] ?? null;
            if (!$bundle) {
                flash('error', 'Choose a scan bundle.');
                redirect($buyReturn);
            }
            $scans = $bundle['scans'];
            $cents = $bundle['cents'];
        }
        $kind = 'scan_bundle';
        $unitPrice = $cents / 100;
        $item = number_format($scans) . ' AI scans (scan pool)';
    } else {
        redirect($buyReturn);
    }

    $acct = $eft ? null : payfast_platform_account();
    $ref = mentor_purchase_reference($mid, $eft ? 'EFT' : 'MP');
    $pdo = db();
    $pdo->beginTransaction();
    try {
        db_exec(
            "INSERT INTO mentor_purchases (mentor_id, admin_id, reference, kind, product_id, quantity, unit_price, scans, amount, expiry_days, device_limit, item_name, status, sandbox, created_at, updated_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)",
            [$mid, $admin['id'], $ref, $kind, $productId, $qty, $unitPrice, $scans, round($qty * $unitPrice, 2), $days, $kind === 'licences' ? 1 : null,
             $item, !empty($acct['sandbox']) ? 1 : 0, now(), now()]
        );
        if ($eft) {
            $bank = array_intersect_key($config, MENTOR_EFT_FIELDS);
            unset($bank['whatsapp']);
            db_exec('INSERT INTO mentor_eft_payments (purchase_id, bank_details) VALUES (?, ?)', [db_insert_id(), json_encode($bank, JSON_THROW_ON_ERROR)]);
        }
        $pdo->commit();
    } catch (Throwable $e) {
        $pdo->rollBack();
        error_log('Mentor checkout failed: ' . $e->getCode());
        flash('error', 'The purchase could not be created. Please try again.');
        redirect($buyReturn);
    }
    redirect($eft ? 'billing.php?ref=' . rawurlencode($ref) : site_url('pay/payfast.php?ref=' . rawurlencode($ref)));
}

$buy = !$returned && in_array($_GET['buy'] ?? '', ['licences', 'scans'], true) ? $_GET['buy'] : '';
$checkoutReady = $eftEnabled || $payfastEnabled;
$overview = !$returned && $buy === '';
$title = $eftOrder ? 'Bank transfer' : ($returned ? 'PayFast payment' : match ($buy) {
    'licences' => 'Buy licence keys',
    'scans' => 'Buy AI scans',
    default => 'Billing & credits',
});
if ($overview) {
    $credits = mentor_credits($mid);
    $eftColumns = $eftInstalled ? 'e.proof_uploaded_at' : 'NULL AS proof_uploaded_at';
    $eftJoin = $eftInstalled ? ' LEFT JOIN mentor_eft_payments e ON e.purchase_id = mp.id' : '';
    $purchases = db_all("SELECT mp.*, $eftColumns FROM mentor_purchases mp$eftJoin WHERE mp.mentor_id = ? ORDER BY mp.id DESC LIMIT 50", [$mid]);
    $ledger = db_all('SELECT * FROM mentor_credit_ledger WHERE mentor_id = ? ORDER BY id DESC LIMIT 50', [$mid]);
}
admin_header($title, ['assets/billing.css']);
?>
<div class="billing-workspace"<?= $eftOrder ? ' id="eft"' : '' ?>>
<?php if (!$overview): ?>
  <a class="billing-back" href="billing.php">&larr; Billing &amp; credits</a>
<?php endif; ?>

<?php if ($eftOrder):
    $bank = json_decode($eftOrder['bank_details'], true);
    $whatsapp = (string) ($config['whatsapp'] ?? '');
    $status = mentor_eft_status($returned + $eftOrder);
    $approved = $returned['status'] === 'COMPLETE';
    $underReview = $returned['status'] === 'PENDING' && $eftOrder['proof_uploaded_at'];
    $mayUpload = in_array($returned['status'], ['PENDING', 'FAILED'], true);
?>
  <section class="card billing-transfer" aria-labelledby="transfer-status">
    <div class="billing-transfer-heading">
      <div>
        <h2 id="transfer-status"><?= h($status) ?></h2>
        <p><?= h($returned['item_name']) ?></p>
      </div>
      <strong class="billing-amount"><?= money($returned['amount']) ?></strong>
    </div>

    <div class="billing-reference">
      <div>
        <span class="billing-help">Payment reference</span>
        <code><?= h($reference) ?></code>
      </div>
      <button class="btn btn-sm" type="button" data-copy="<?= h($reference) ?>">Copy reference</button>
    </div>

    <?php if ($underReview): ?>
      <p class="billing-status">MentorApp is reviewing your payment. Your <?= $returned['kind'] === 'licences' ? 'licence keys' : 'scans' ?> will be issued after approval.</p>
    <?php elseif ($approved): ?>
      <p class="billing-status"><?= $returned['kind'] === 'licences' ? 'Your purchase is ready. Check your licence keys and available credits.' : number_format((int) $returned['scans']) . ' scans were added to your pool.' ?></p>
      <?php if ($returned['kind'] === 'licences'): ?><a class="btn btn-primary" href="licenses.php?ref=<?= h(rawurlencode($reference)) ?>">View licence keys</a><?php endif; ?>
    <?php endif; ?>

    <?php if ($mayUpload): ?>
      <?php if ($eftOrder['review_note']): ?><p class="alert alert-info"><?= h($eftOrder['review_note']) ?></p><?php endif; ?>
      <?php if ($underReview): ?>
        <details class="admin-editor billing-details"<?= isset($_GET['proof']) ? ' open' : '' ?>>
          <summary>Bank details and proof</summary>
      <?php endif; ?>
      <div class="billing-transfer-grid">
        <section>
          <h3>Bank details</h3>
          <dl class="dl">
            <?php foreach ($bank as $key => $value): ?>
              <dt><?= h(MENTOR_EFT_FIELDS[$key]) ?></dt><dd><?= h($value) ?></dd>
            <?php endforeach; ?>
          </dl>
          <p class="billing-help">Pay the amount shown above and use your payment reference.</p>
        </section>
        <section>
          <h3><?= $eftOrder['proof_uploaded_at'] ? 'Replace proof' : 'Send proof of payment' ?></h3>
          <form method="post" enctype="multipart/form-data">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="eft_proof">
            <input type="hidden" name="reference" value="<?= h($reference) ?>">
            <label for="eft-proof">Payment receipt
              <input id="eft-proof" type="file" name="proof" accept="application/pdf,image/jpeg,image/png" aria-describedby="eft-proof-help" required>
            </label>
            <p class="billing-help" id="eft-proof-help">PDF, JPG or PNG up to 2 MB</p>
            <button class="btn btn-primary" type="submit"><?= $eftOrder['proof_uploaded_at'] ? 'Replace proof' : 'Upload proof' ?></button>
          </form>
          <?php if ($whatsapp !== ''): ?>
            <p class="billing-whatsapp"><a href="https://wa.me/<?= h($whatsapp) ?>?text=<?= h(rawurlencode('Proof of payment for ' . $reference)) ?>" target="_blank" rel="noopener">Send via WhatsApp</a> <span class="billing-help">+<?= h($whatsapp) ?></span></p>
          <?php endif; ?>
        </section>
      </div>
      <?php if ($underReview): ?></details><?php endif; ?>
    <?php endif; ?>
  </section>

<?php elseif ($returned): ?>
  <section class="card billing-transfer" aria-labelledby="payfast-status">
    <div class="billing-transfer-heading">
      <div>
        <h2 id="payfast-status"><?= h(ucfirst(strtolower($returned['status']))) ?></h2>
        <p><?= h($returned['item_name']) ?></p>
      </div>
      <strong class="billing-amount"><?= money($returned['amount']) ?></strong>
    </div>
    <div class="billing-reference">
      <div><span class="billing-help">Payment reference</span><code><?= h($reference) ?></code></div>
    </div>
    <?php if ($returned['status'] === 'COMPLETE'): ?>
      <?php if ($returned['kind'] === 'licences'): ?>
        <a class="btn btn-primary" href="licenses.php?ref=<?= h(rawurlencode($reference)) ?>">View licence keys</a>
      <?php else: ?>
        <p><?= number_format((int) $returned['scans']) ?> scans were added to your pool.</p>
      <?php endif; ?>
    <?php elseif ($returned['status'] === 'PENDING'): ?>
      <p>Waiting for PayFast to confirm your payment.</p>
      <?php if ($payfastEnabled): ?>
        <a class="btn" href="<?= h(site_url('pay/payfast.php?ref=' . rawurlencode($reference))) ?>">Open PayFast</a>
      <?php endif; ?>
    <?php endif; ?>
  </section>

<?php elseif ($buy !== ''): ?>
  <?php if ($payfastEnabled && PAYFAST_SANDBOX): ?><div class="alert alert-info">PayFast is in sandbox mode for test purchases.</div><?php endif; ?>
  <?php if (!$checkoutReady): ?>
    <p class="alert alert-info">Checkout is unavailable while payment details are being set up.</p>
  <?php endif; ?>
  <form method="post" class="card billing-checkout"<?= $buy === 'scans' ? ' data-scan-tiers="' . h(json_encode(array_values($bundles), JSON_THROW_ON_ERROR)) . '" data-scan-max="' . SCAN_BUNDLE_MAX_CENTS . '"' : '' ?>>
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="<?= $buy === 'licences' ? 'buy_licences' : 'buy_scans' ?>">
    <?php if ($buy === 'licences'): ?>
      <?php if ($products): ?>
        <div class="billing-licence-fields">
          <label>Product
            <select name="product_id">
              <?php foreach ($products as $product): ?><option value="<?= (int) $product['id'] ?>"><?= h($product['name']) ?></option><?php endforeach; ?>
            </select>
          </label>
          <label>Quantity
            <input type="number" name="quantity" min="1" max="100" value="1" required data-unit="<?= h($price) ?>" data-total="licTotal">
          </label>
        </div>
        <details class="admin-editor billing-details">
          <summary>Key settings</summary>
          <div class="admin-editor-body">
            <div class="row3">
              <label>Days valid <input type="number" name="expiry_days" min="0" max="3660" placeholder="Product default"></label>
            </div>
            <p class="billing-help">Leave blank to use the product default. Enter 0 days for keys that never expire.</p>
          </div>
        </details>
        <p class="billing-help">Each key works only on the device where it is first activated.</p>
        <div class="billing-reference">
          <div><span class="billing-help">Total</span><strong class="billing-amount" id="licTotal" aria-live="polite"><?= money($price) ?></strong></div>
          <span class="billing-help"><?= money($price) ?> per key</span>
        </div>
      <?php else: ?>
        <p>Create a <a href="products.php">signal product</a> to buy licence keys for it.</p>
      <?php endif; ?>
    <?php else:
        $customScans = filter_var($_GET['custom_scans'] ?? null, FILTER_VALIDATE_INT);
        $customSelected = $customScans !== false;
        $customScans = $customSelected ? $customScans : SCAN_BUNDLE_STARTER_SCANS;
        $customCents = scan_bundle_quote($customScans, $bundles);
    ?>
      <fieldset class="billing-bundles">
        <legend>Choose a scan bundle</legend>
        <?php foreach ($bundles as $bundle): ?>
          <label class="billing-bundle">
            <input type="radio" name="bundle" value="<?= (int) $bundle['scans'] ?>"<?= !$customSelected && $bundle['scans'] === SCAN_BUNDLE_STARTER_SCANS ? ' checked' : '' ?>>
            <span><strong><?= number_format($bundle['scans']) ?> scans</strong><span class="billing-help"><?= money($bundle['cents'] / 100 / $bundle['scans']) ?> per scan</span></span>
            <strong><?= money($bundle['cents'] / 100) ?></strong>
          </label>
        <?php endforeach; ?>
        <label class="billing-bundle">
          <input type="radio" name="bundle" value="custom"<?= $customSelected ? ' checked' : '' ?>>
          <strong>Custom quantity</strong>
          <strong>From <?= money(SCAN_BUNDLE_STARTER_CENTS / 100) ?></strong>
        </label>
      </fieldset>
      <div class="billing-custom" data-custom-scans>
        <div class="billing-custom-grid">
          <label for="custom-scan-quantity">Number of scans
            <input id="custom-scan-quantity" type="number" name="custom_scans" step="1" min="<?= SCAN_BUNDLE_STARTER_SCANS ?>" inputmode="numeric" value="<?= (int) $customScans ?>">
          </label>
          <div>
            <span class="billing-help">Custom total</span>
            <output class="billing-amount" data-scan-total for="custom-scan-quantity" aria-live="polite"><?= $customCents === null ? '—' : money($customCents / 100) ?></output>
          </div>
        </div>
        <p class="billing-help" data-scan-rate><?= $customCents === null ? 'Enter a quantity within the online purchase limit.' : money($customCents / 100 / $customScans) . ' per scan' ?></p>
      </div>
      <p class="billing-help">Orders over <?= money(SCAN_BUNDLE_MAX_CENTS / 100) ?> need a quote. <a href="mailto:<?= h($scanSupport . '?subject=' . rawurlencode('MentorApp custom scan quote')) ?>">Contact support</a></p>
      <p class="billing-help">Your pool covers redeem codes and free scans for new students. Student purchases in the app are separate.</p>
    <?php endif; ?>

    <?php if (($buy === 'scans' || $products) && $checkoutReady): ?>
      <div class="billing-actions">
        <?php if ($eftEnabled): ?><button class="btn btn-primary" type="submit" name="method" value="eft">Pay by bank transfer</button><?php endif; ?>
        <?php if ($payfastEnabled): ?><button class="btn<?= $eftEnabled ? '' : ' btn-primary' ?>" type="submit" name="method" value="payfast">Pay with PayFast</button><?php endif; ?>
      </div>
    <?php endif; ?>
  </form>
  <?php if ($buy === 'scans'): ?><script src="<?= h(site_asset_url('assets/scan-checkout.js')) ?>"></script><?php endif; ?>

<?php else: ?>
  <?php if ($reference !== ''): ?><p class="alert alert-info">This purchase is unavailable.</p><?php endif; ?>
  <?php if (!$checkoutReady): ?>
    <p class="alert alert-info">Checkout is unavailable while payment details are being set up.
      <?php if (is_super()): ?><a href="super_eft.php?settings=1">Set up bank transfer</a><?php endif; ?>
    </p>
  <?php endif; ?>

  <div class="billing-balances">
    <section class="card billing-balance">
      <div><h2>Scan pool</h2><strong class="billing-amount"><?= number_format($credits['scan']) ?></strong></div>
      <?php if ($checkoutReady): ?><a class="btn btn-primary" href="?buy=scans">Buy AI scans</a><?php endif; ?>
    </section>
    <section class="card billing-balance">
      <div><h2>Licence credits</h2><strong class="billing-amount"><?= (int) $credits['licence'] ?></strong></div>
      <?php if ($checkoutReady): ?><a class="btn" href="?buy=licences">Buy licence keys</a><?php endif; ?>
    </section>
  </div>

  <section class="card billing-purchases" aria-labelledby="billing-purchases-title">
    <h2 id="billing-purchases-title">Purchases</h2>
    <?php if ($purchases): ?>
      <ul class="billing-orders" role="list">
        <?php foreach ($purchases as $purchase):
            $isEft = strpos($purchase['reference'], 'EFT-') === 0;
            $status = $isEft ? mentor_eft_status($purchase) : ucfirst(strtolower($purchase['status']));
            $detailUrl = '?ref=' . rawurlencode($purchase['reference']) . ($isEft ? '#eft' : '');
            $detailLabel = !$isEft ? 'View payment' : ($status === 'Awaiting proof' ? 'Continue transfer' : 'View transfer');
        ?>
          <li class="billing-order">
            <div class="billing-order-info">
              <strong><?= h($purchase['item_name']) ?></strong>
              <div class="billing-order-meta">
                <time datetime="<?= h(str_replace(' ', 'T', $purchase['created_at'])) ?>"><?= h(date('j M Y, H:i', strtotime($purchase['created_at']))) ?></time>
                <span><?= h($purchase['reference']) ?></span>
                <?php if ($purchase['sandbox']): ?><span class="badge">Test</span><?php endif; ?>
              </div>
            </div>
            <div class="billing-order-status">
              <strong><?= money($purchase['amount']) ?></strong>
              <span class="badge<?= $purchase['status'] === 'COMPLETE' ? ' ok' : ($purchase['status'] === 'FAILED' ? ' bad' : '') ?>"><?= h($status) ?></span>
            </div>
            <a class="btn btn-sm" href="<?= h($detailUrl) ?>" aria-label="<?= h($detailLabel . ' ' . $purchase['reference']) ?>"><?= h($detailLabel) ?></a>
          </li>
        <?php endforeach; ?>
      </ul>
    <?php else: ?>
      <p class="muted">No purchases yet.</p>
    <?php endif; ?>
  </section>

  <details class="card admin-editor billing-history">
    <summary>Credit history</summary>
    <div class="admin-editor-body">
      <div class="table-wrap"><table>
        <thead><tr><th>When</th><th>Pool</th><th>Change</th><th>Balance</th><th>Reason</th><th>Ref / note</th></tr></thead>
        <tbody>
        <?php foreach ($ledger as $entry): ?>
          <tr><td class="small nowrap"><?= h($entry['created_at']) ?></td><td><?= $entry['kind'] === 'scan' ? 'Scans' : 'Licences' ?></td>
            <td class="<?= $entry['delta'] < 0 ? 'neg' : 'pos' ?>"><?= $entry['delta'] > 0 ? '+' : '' ?><?= number_format((int) $entry['delta']) ?></td><td><?= number_format((int) $entry['balance_after']) ?></td>
            <td><?= h($entry['reason']) ?></td><td class="small"><?= h(trim($entry['ref'] . ' ' . $entry['note'])) ?></td></tr>
        <?php endforeach; if (!$ledger): ?><tr><td colspan="6" class="muted">No credit movements yet.</td></tr><?php endif; ?>
        </tbody>
      </table></div>
    </div>
  </details>
  <?php if (is_super() && $checkoutReady): ?>
    <p class="small"><a href="super_eft.php?settings=1">Manage bank details and checkout options</a></p>
  <?php endif; ?>
<?php endif; ?>
</div>
<?php
admin_footer();
