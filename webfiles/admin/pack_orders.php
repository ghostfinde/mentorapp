<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/student_commerce.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$ready = student_commerce_installed();
$id = max(0, (int) ($_GET['id'] ?? 0));
$statusLabels = ['awaiting_proof' => 'Awaiting proof', 'review' => 'Ready to review', 'approved' => 'Approved', 'changes_requested' => 'Changes requested'];
$kindLabels = ['scan' => 'Scan packs', 'licence' => 'Licence keys'];
$kind = clean_str($_GET['kind'] ?? '', 12);
$status = clean_str($_GET['status'] ?? '', 20);
$filters = [];
if (isset($kindLabels[$kind])) {
    $filters['kind'] = $kind;
}
if (isset($statusLabels[$status])) {
    $filters['status'] = $status;
}
$listUrl = 'pack_orders.php' . ($filters ? '?' . http_build_query($filters) : '');

if (isset($_GET['proof'])) {
    $proofId = (int) $_GET['proof'];
    $proof = $ready ? db_one('SELECT proof_mime, proof_data FROM student_scan_orders WHERE id = ? AND mentor_id = ?', [$proofId, $mid]) : null;
    if (!$proof || !isset(MENTOR_EFT_PROOF_TYPES[$proof['proof_mime']]) || $proof['proof_data'] === null) {
        http_response_code(404);
        exit('Proof of payment not found.');
    }
    $inline = ($_GET['view'] ?? '') === '1';
    header('Cache-Control: private, no-store');
    header('X-Frame-Options: SAMEORIGIN');
    header("Content-Security-Policy: default-src 'none'; frame-ancestors 'self'; form-action 'none'; base-uri 'none'");
    header('Content-Type: ' . $proof['proof_mime']);
    $filename = 'student-payment-proof-' . $proofId . '.' . MENTOR_EFT_PROOF_TYPES[$proof['proof_mime']];
    header('Content-Disposition: ' . ($inline ? 'inline' : 'attachment') . '; filename="' . $filename . '"');
    header('Content-Length: ' . strlen($proof['proof_data']));
    echo $proof['proof_data'];
    exit;
}
if ($ready && $_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $id = post_int('id');
    $action = post_str('action', 20);
    $note = post_str('note', 500);
    try {
        if (!in_array($action, ['approve', 'request_changes'], true)) {
            throw new DomainException('Choose an approval action.');
        }
        if ($action === 'approve' && !post_bool('payment_received')) {
            throw new DomainException('Confirm that the payment has cleared in your account before approving.');
        }
        if ($action === 'request_changes' && $note === '') {
            throw new DomainException('Tell the student what needs correcting.');
        }
        scan_order_review($mid, $id, post_int('proof_version'), (int) current_admin()['id'], $action === 'approve', $note);
        flash('success', $action === 'approve' ? 'Payment approved. The student’s purchase has been fulfilled.' : 'Changes requested. The student can upload new proof.');
    } catch (DomainException $error) {
        flash('error', $error->getMessage());
    }
    redirect('pack_orders.php?' . http_build_query(['id' => $id] + $filters));
}
$orderFields = 'o.' . implode(', o.', array_map('trim', explode(',', SCAN_ORDER_FIELDS)));
$order = $ready && $id > 0 ? db_one(
    'SELECT ' . $orderFields . ', u.name AS member_name, u.email AS member_email
     FROM student_scan_orders o JOIN students s ON s.id = o.student_id AND s.mentor_id = o.mentor_id
     LEFT JOIN users u ON u.id = s.user_id WHERE o.id = ? AND o.mentor_id = ?', [$id, $mid]
) : null;
$rows = [];
$reviewCount = 0;
$licencesNeedStock = false;
if ($ready && $id === 0) {
    if ((int) $mentor['licence_credits'] <= 0) {
        $licencesNeedStock = in_array(false, array_column(student_licence_products($mentor), 'in_stock'), true);
    }
    $reviewCount = (int) db_val("SELECT COUNT(*) FROM student_scan_orders WHERE mentor_id = ? AND status = 'review'", [$mid]);
    [$limit, $offset, $page] = pager(15);
    $where = 'o.mentor_id = ?';
    $params = [$mid];
    if (isset($filters['kind'])) {
        $where .= ' AND o.order_kind = ?';
        $params[] = $kind;
    }
    if (isset($filters['status'])) {
        $where .= ' AND o.status = ?';
        $params[] = $status;
    }
    $rows = db_all(
        "SELECT o.id, o.reference, o.pack_name, o.order_kind, o.amount_zar, o.amount_usd, o.status, u.name AS member_name
         FROM student_scan_orders o JOIN students s ON s.id = o.student_id AND s.mentor_id = o.mentor_id
         LEFT JOIN users u ON u.id = s.user_id WHERE $where
         ORDER BY o.status = 'review' DESC, o.updated_at DESC, o.id DESC LIMIT $limit OFFSET $offset", $params
    );
}
admin_header($id > 0 ? 'Review student payment' : 'Mentor billing', ['assets/bank-transfers.css', 'assets/student-commerce.css']);
?>
<?php if ($id > 0): ?>
  <div class="commerce-links"><a href="<?= h($listUrl) ?>">&larr; Mentor billing</a></div>
<?php else: ?>
  <nav class="commerce-actions" aria-label="Billing workspace">
    <a class="btn btn-primary" href="pack_checkout.php">Payment methods &amp; terms</a>
    <a class="btn" href="billing.php">Platform credits</a>
    <?php if (!empty(mentor_eft_config()['payfast_enabled'])): ?>
      <a class="btn" href="payments.php">PayFast history</a>
    <?php endif; ?>
  </nav>
  <nav class="commerce-links commerce-store-links" aria-label="Store settings">
    <a href="packs.php">Scan pack prices</a>
    <a href="products.php">Licence prices</a>
    <a href="plans.php">Subscription plans</a>
    <a href="codes.php">Redeem codes</a>
  </nav>
<?php endif; ?>
<?php if (!$ready): ?>
  <p class="alert alert-info">Apply database upgrade 006 to receive purchases.</p>
<?php elseif ($id > 0): ?>
  <?php if (!$order): ?><p class="alert alert-error">Purchase not found.</p><?php else:
    $details = scan_order_format($order, true);
    $method = $details['method'] ?? [];
    $isLicence = $order['order_kind'] === 'licence';
    ?>
    <div class="grid2">
      <section class="card">
        <div class="commerce-title"><h2><?= h($order['pack_name']) ?></h2><span class="badge"><?= h($statusLabels[$order['status']]) ?></span></div>
        <dl class="dl">
          <dt>Reference</dt><dd><strong><?= h($order['reference']) ?></strong> <button class="btn btn-sm" type="button" data-copy="<?= h($order['reference']) ?>">Copy</button></dd>
          <dt>Student</dt><dd><?= h($order['member_name'] ?: 'Student #' . $order['student_id']) ?></dd>
          <dt>Email</dt><dd><?= h($order['member_email'] ?: '—') ?></dd>
          <dt>Price</dt><dd><?= h(scan_order_price_label($order)) ?></dd>
          <?php if ($isLicence): ?>
            <dt>Type</dt><dd>One-time licence</dd>
          <?php else: ?>
            <dt>Scans</dt><dd><?= number_format((int) $order['scans']) ?></dd>
          <?php endif; ?>
          <dt>Method</dt><dd><?= h($method['label'] ?? '—') ?></dd>
          <?php if (isset($method['amount_usdt'])): ?>
            <dt>USDT</dt><dd><?= h($method['amount_usdt'] . ' USDT · ' . $method['network']) ?></dd>
          <?php endif; ?>
        </dl>
        <div class="commerce-actions">
          <a class="btn" href="student_chat.php?student=<?= (int) $order['student_id'] ?>">Chat with student</a>
          <?php if ($details['has_proof']): ?>
            <a class="btn btn-primary" href="?proof=<?= $id ?>&amp;view=1" target="_blank" rel="noopener"
               data-open-proof data-proof-reference="<?= h($order['reference']) ?>" data-proof-mime="<?= h($order['proof_mime']) ?>">View proof</a>
          <?php endif; ?>
        </div>
        <?php if ($details['terms'] !== ''): ?>
          <details class="checkout-terms"><summary>Terms accepted at purchase</summary><p><?= nl2br(h($details['terms'])) ?></p></details>
        <?php endif; ?>
      </section>
      <section class="card">
        <h2>Payment review</h2>
        <?php if ($order['status'] === 'review'): ?>
          <?php if ($isLicence): ?>
            <p class="muted">Confirm that you received the payment. Approval issues a one-time key using one available licence credit or an eligible purchased key and loads the robot on the student's purchase device.</p>
          <?php else: ?>
            <p class="muted">Confirm that you received the payment for this reference. Approval adds the pack once and deducts <?= number_format((int) $order['scans']) ?> scans from your pool.</p>
          <?php endif; ?>
          <form method="post">
            <?= csrf_field() ?>
            <input type="hidden" name="id" value="<?= $id ?>">
            <input type="hidden" name="proof_version" value="<?= (int) $order['proof_version'] ?>">
            <label>Note to student <textarea name="note" rows="3" maxlength="500" placeholder="Required if proof needs correcting"></textarea></label>
            <label class="inline commerce-received"><input type="checkbox" name="payment_received" value="1" required> I confirm this payment has cleared in my account.</label>
            <div class="commerce-actions">
              <button class="btn btn-primary" name="action" value="approve"><?= $isLicence ? 'Approve &amp; activate licence' : 'Approve &amp; allocate scans' ?></button>
              <button class="btn" name="action" value="request_changes" formnovalidate>Request new proof</button>
            </div>
          </form>
        <?php else: ?>
          <p><?= h($statusLabels[$order['status']]) ?></p>
          <?php if ($isLicence && $order['licence_id']): ?><a href="licenses.php?generated=<?= (int) $order['licence_id'] ?>">View issued licence</a><?php endif; ?>
          <?php if ($order['review_note']): ?><p class="muted"><?= nl2br(h($order['review_note'])) ?></p><?php endif; ?>
        <?php endif; ?>
      </section>
    </div>
    <?php if ($details['has_proof']): ?>
      <dialog id="eft-proof" class="eft-proof-dialog" aria-labelledby="eft-proof-title">
        <header class="eft-dialog-header">
          <div><h2 id="eft-proof-title">Proof of payment</h2><p class="muted small" data-proof-reference></p></div>
          <form method="dialog"><button type="submit" class="btn" autofocus>Close</button></form>
        </header>
        <div class="eft-proof-stage" data-proof-stage></div>
        <footer class="eft-dialog-actions">
          <a class="btn" data-proof-review hidden>Review</a>
          <a class="btn" data-proof-open target="_blank" rel="noopener">Open in new tab</a>
          <a class="btn" data-proof-download>Download</a>
        </footer>
      </dialog>
      <script src="<?= h(site_asset_url('assets/bank-proof-viewer.js')) ?>"></script>
    <?php endif; ?>
  <?php endif; ?>
<?php else: ?>
  <?php if ($licencesNeedStock): ?>
    <p class="alert alert-info">At least one priced licence is sold out. <a href="billing.php?buy=licences">Buy licence credits</a> to make it available for student checkout.</p>
  <?php endif; ?>
  <section class="card" aria-labelledby="student-purchases">
    <div class="commerce-title">
      <h2 id="student-purchases">Student purchases</h2>
      <a class="btn btn-sm<?= $reviewCount ? ' btn-primary' : '' ?>" href="?status=review"><?= number_format($reviewCount) ?> ready to review</a>
    </div>
    <form class="commerce-filters" method="get" aria-label="Filter student purchases">
      <label>Purchase type
        <select name="kind">
          <option value="">All types</option>
          <?php foreach ($kindLabels as $value => $label): ?>
            <option value="<?= h($value) ?>"<?= selected($kind, $value) ?>><?= h($label) ?></option>
          <?php endforeach; ?>
        </select>
      </label>
      <label>Status
        <select name="status">
          <option value="">All statuses</option>
          <?php foreach ($statusLabels as $value => $label): ?>
            <option value="<?= h($value) ?>"<?= selected($status, $value) ?>><?= h($label) ?></option>
          <?php endforeach; ?>
        </select>
      </label>
      <div class="commerce-actions">
        <button class="btn" type="submit">Filter</button>
        <?php if ($filters): ?><a class="btn" href="pack_orders.php">Clear</a><?php endif; ?>
      </div>
    </form>
    <?php if (!$rows): ?>
      <p class="muted"><?= $filters ? 'No purchases match these filters.' : 'Student scan pack and licence purchases will appear here.' ?></p>
    <?php else: ?>
      <div class="commerce-order-list">
        <?php foreach ($rows as $row):
            $orderUrl = '?' . http_build_query(['id' => (int) $row['id']] + $filters);
            $itemLabel = $row['order_kind'] === 'licence' ? 'Licence key' : 'Scan pack';
            $badgeStyle = match ($row['status']) { 'approved' => ' ok', 'review' => ' commerce-badge-review', default => '' };
            ?>
          <a class="commerce-order" href="<?= h($orderUrl) ?>">
            <div><strong><?= h($row['pack_name']) ?></strong><span class="muted small"><?= h($itemLabel . ' · ' . ($row['member_name'] ?: 'Student') . ' · ' . $row['reference']) ?></span></div>
            <div><strong><?= h(scan_order_price_label($row)) ?></strong><span class="badge<?= $badgeStyle ?>"><?= h($statusLabels[$row['status']]) ?></span></div>
          </a>
        <?php endforeach; ?>
      </div>
    <?php endif; ?>
    <?= pager_links($page, count($rows), $limit, $filters) ?>
  </section>
<?php endif; ?>
<?php admin_footer(); ?>
