<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/mentor_eft.php';

$admin = require_super();
header('Cache-Control: private, no-store');
if (isset($_GET['notices'])) {
    header('Content-Type: application/json; charset=UTF-8');
    $notices = mentor_eft_notices();
    echo json_encode($notices + ['summary' => mentor_eft_notice_text($notices)], JSON_THROW_ON_ERROR);
    exit;
}
$config = mentor_eft_config();
$installed = mentor_eft_installed();
$noticesInstalled = mentor_eft_notices_installed();
$noticeColumns = $noticesInstalled ? 'e.notice_version, e.seen_version' : '0 AS notice_version, 0 AS seen_version';
$id = (int) ($_GET['id'] ?? 0);
$settings = isset($_GET['settings']);

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'settings') {
        $draft = [];
        foreach (MENTOR_EFT_FIELDS as $key => $label) {
            $draft[$key] = post_str($key, 120);
        }
        $draft['payfast_enabled'] = (bool) post_bool('payfast_enabled');
        $bank = $draft;
        $bank['whatsapp'] = mentor_eft_whatsapp($draft['whatsapp']);
        $requiredBank = array_intersect_key($bank, array_diff_key(MENTOR_EFT_FIELDS, ['whatsapp' => true]));
        $_SESSION['mentor_checkout_draft'] = $draft;
        unset($_SESSION['mentor_checkout_saved']);

        if (array_filter($requiredBank, static fn ($value) => $value !== '') && (!mentor_eft_bank_ready($bank)
            || !ctype_digit($bank['account_number']) || !ctype_digit($bank['branch_code']))) {
            flash('error', 'Fill in all bank details. Use digits for the account number and branch code.');
        } elseif ($bank['whatsapp'] === null) {
            flash('error', 'Enter a valid WhatsApp number, such as 082 123 4567 or +27 82 123 4567.');
        } else {
            $pdo = db();
            try {
                $pdo->beginTransaction();
                $current = (string) db_val("SELECT v FROM platform_settings WHERE k = 'mentor_checkout' FOR UPDATE");
                if (!hash_equals(hash('sha256', $current), post_str('settings_version', 64))) {
                    $pdo->rollBack();
                    flash('error', 'Payment settings changed while you were editing. Review your draft and save again if it is correct.');
                } else {
                    setting_set('mentor_checkout', json_encode($bank, JSON_THROW_ON_ERROR));
                    $pdo->commit();
                    unset($_SESSION['mentor_checkout_draft']);
                    $_SESSION['mentor_checkout_saved'] = true;
                    flash('success', 'Payment settings saved.');
                }
            } catch (Throwable $e) {
                if ($pdo->inTransaction()) {
                    $pdo->rollBack();
                }
                error_log('Mentor checkout settings save failed: ' . $e->getCode());
                flash('error', 'The payment settings could not be saved. Your draft is still here.');
            }
        }
        redirect('super_eft.php?settings=1');
    }

    if ($installed && in_array($action, ['approve', 'request_proof'], true)) {
        $id = post_int('id');
        $note = post_str('review_note', 255);
        $approve = $action === 'approve';
        if ($approve && !post_bool('received')) {
            flash('error', 'Confirm that the amount and reference match a deposit in the receiving account.');
        } elseif (!$approve && $note === '') {
            flash('error', 'Tell the mentor what to check or resend.');
        } else {
            try {
                if (mentor_eft_review($id, (int) $admin['id'], $approve, $note)) {
                    flash('success', $approve ? 'Transfer approved and purchase fulfilled.' : 'The mentor can now see your note and send updated proof.');
                } else {
                    flash('info', 'This transfer has already been closed or is unavailable.');
                }
            } catch (Throwable $e) {
                error_log('Mentor EFT review failed: ' . $e->getCode());
                flash('error', 'The review could not be saved. Please try again.');
            }
        }
        redirect('super_eft.php?id=' . $id);
    }
    redirect('super_eft.php');
}

if (isset($_GET['proof'])) {
    $id = (int) $_GET['proof'];
    $proof = $installed ? db_one("SELECT proof_mime, proof_data, $noticeColumns FROM mentor_eft_payments e WHERE purchase_id = ?", [$id]) : null;
    if (!$proof || !isset(MENTOR_EFT_PROOF_TYPES[$proof['proof_mime']]) || $proof['proof_data'] === null) {
        http_response_code(404);
        exit('Proof of payment not found.');
    }
    $inline = isset($_GET['view']);
    header('Cross-Origin-Resource-Policy: same-origin');
    if ($inline) {
        if ((int) $proof['seen_version'] < (int) $proof['notice_version']) {
            mentor_eft_mark_seen($id, (int) $proof['notice_version']);
        }
        header('X-Frame-Options: SAMEORIGIN');
        header("Content-Security-Policy: default-src 'none'; frame-ancestors 'self'; form-action 'none'; base-uri 'none'");
    }
    header('Content-Type: ' . $proof['proof_mime']);
    header('Content-Disposition: ' . ($inline ? 'inline' : 'attachment') . '; filename="payment-proof-' . $id . '.' . MENTOR_EFT_PROOF_TYPES[$proof['proof_mime']] . '"');
    header('Content-Length: ' . strlen($proof['proof_data']));
    echo $proof['proof_data'];
    exit;
}

$transfer = $installed && $id > 0 ? db_one(
    "SELECT p.*, m.app_name, m.code, m.contact_email, e.bank_details, e.proof_mime, e.proof_uploaded_at, e.reviewed_at, e.review_note,
            $noticeColumns, a.name AS reviewer
     FROM mentor_eft_payments e JOIN mentor_purchases p ON p.id = e.purchase_id JOIN mentors m ON m.id = p.mentor_id
     LEFT JOIN admins a ON a.id = e.reviewed_by WHERE p.id = ?",
    [$id]
) : null;
if ($id > 0 && !$transfer) {
    http_response_code(404);
}
if (!$settings && $transfer && (int) $transfer['seen_version'] < (int) $transfer['notice_version']) {
    mentor_eft_mark_seen($id, (int) $transfer['notice_version']);
}

admin_header($settings ? 'Bank transfer settings' : ($id > 0 ? 'Review bank transfer' : 'Bank transfers'), ['assets/bank-transfers.css']);
?>
<?php if (!$installed): ?>
  <p class="alert alert-info">Apply database upgrade 004 to enable bank transfers and receive proof of payment.</p>
<?php endif; ?>
<?php if ($settings):
    $draft = $_SESSION['mentor_checkout_draft'] ?? null;
    $values = $draft ?? $config;
    $saved = !empty($_SESSION['mentor_checkout_saved']);
    unset($_SESSION['mentor_checkout_saved']);
    $whatsapp = $draft ? $draft['whatsapp'] : '+' . (($config['whatsapp'] ?? '') ?: '27');
?>
  <form method="post" class="card" autocomplete="off" data-payment-settings="<?= h(hash('sha256', csrf_token())) ?>" data-payment-saved="<?= $saved ? '1' : '0' ?>">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="settings">
    <input type="hidden" name="settings_version" value="<?= h(hash('sha256', setting_get('mentor_checkout'))) ?>">
    <p class="muted">These details appear to mentors paying by bank transfer. To stop offering new transfers, clear the bank details.</p>
    <div class="row3">
      <?php foreach (MENTOR_EFT_FIELDS as $key => $label): ?>
        <label><?= h($label) ?>
          <?php if ($key === 'whatsapp'): ?>
            <input type="tel" name="whatsapp" maxlength="120" placeholder="+27 82 123 4567" aria-describedby="checkout-whatsapp-help" value="<?= h($whatsapp) ?>">
            <span id="checkout-whatsapp-help" class="muted small">Enter a local or international number. Leave blank or keep +27 if you don’t use WhatsApp.</span>
          <?php else: ?>
            <input type="text" name="<?= h($key) ?>" maxlength="120"
              <?= in_array($key, ['account_number', 'branch_code'], true) ? 'inputmode="numeric"' : '' ?> value="<?= h($values[$key] ?? '') ?>">
          <?php endif; ?>
        </label>
      <?php endforeach; ?>
    </div>
    <label class="inline"><input type="checkbox" name="payfast_enabled" value="1"<?= checked($values['payfast_enabled'] ?? false) ?>> Enable PayFast checkout for mentors and students</label>
    <p data-payment-draft-notice class="muted small" role="status"<?= $draft ? '' : ' hidden' ?>>Your draft is still here. Save payment settings to publish your changes.</p>
    <div class="row">
      <button class="btn btn-primary" type="submit">Save payment settings</button>
      <a class="btn" href="super_eft.php">Back to transfers</a>
    </div>
  </form>
  <script src="<?= h(site_asset_url('assets/payment-settings.js')) ?>"></script>
<?php elseif ($id > 0): ?>
  <div class="row eft-review-links">
    <a href="super_eft.php">Back to transfers</a>
    <?php if (!empty($transfer['proof_uploaded_at'])): ?>
      <a class="btn" href="?proof=<?= $id ?>&amp;view=1" target="_blank" rel="noopener" data-open-proof
        data-proof-reference="<?= h($transfer['reference']) ?>" data-proof-mime="<?= h($transfer['proof_mime']) ?>">View proof</a>
    <?php endif; ?>
  </div>
  <?php if (!$transfer): ?>
    <p class="card muted">Bank transfer not found.</p>
  <?php else:
      $bank = json_decode($transfer['bank_details'], true);
      $open = in_array($transfer['status'], ['PENDING', 'FAILED'], true);
  ?>
    <div class="card eft-transfer-details">
      <h2><?= h($transfer['item_name']) ?></h2>
      <dl class="dl">
        <dt>Mentor</dt><dd><?= h($transfer['app_name'] . ' · ' . $transfer['code']) ?><?= $transfer['contact_email'] ? ' · ' . h($transfer['contact_email']) : '' ?></dd>
        <dt>Reference</dt><dd><code><?= h($transfer['reference']) ?></code></dd>
        <dt>Amount</dt><dd><strong><?= money($transfer['amount']) ?></strong></dd>
        <dt>Receiving account</dt><dd><?= h($bank['bank_name']) ?> · <?= h($bank['account_holder']) ?> · ending in <?= h(substr($bank['account_number'], -4)) ?></dd>
        <dt>Status</dt><dd><?= h(mentor_eft_status($transfer)) ?></dd>
        <?php if ($transfer['reviewed_at']): ?>
          <dt>Last reviewed</dt><dd><?= h($transfer['reviewed_at']) ?><?= $transfer['reviewer'] ? ' · ' . h($transfer['reviewer']) : '' ?></dd>
        <?php endif; ?>
        <?php if ($transfer['review_note']): ?>
          <dt>Review note</dt><dd><?= h($transfer['review_note']) ?></dd>
        <?php endif; ?>
      </dl>
    </div>
    <?php if (!$transfer['proof_uploaded_at']): ?>
      <p class="card muted small">No proof uploaded. Check WhatsApp if the mentor sent it there.</p>
    <?php endif; ?>
    <?php if ($open): ?>
      <div class="grid2">
        <form method="post" class="card">
          <?= csrf_field() ?>
          <input type="hidden" name="action" value="approve">
          <input type="hidden" name="id" value="<?= $id ?>">
          <h2>Approve transfer</h2>
          <label class="inline"><input type="checkbox" name="received" value="1" required> I verified that the amount and reference match a deposit in the receiving account.</label>
          <p><button class="btn btn-primary" type="submit">Approve and fulfil purchase</button></p>
        </form>
        <form method="post" class="card">
          <?= csrf_field() ?>
          <input type="hidden" name="action" value="request_proof">
          <input type="hidden" name="id" value="<?= $id ?>">
          <h2>Request updated proof</h2>
          <label>Message for the mentor <input type="text" name="review_note" maxlength="255" required></label>
          <button class="btn" type="submit">Request proof</button>
        </form>
      </div>
    <?php endif; ?>
  <?php endif; ?>
<?php else:
    [$limit, $offset, $page] = pager(25);
    $transfers = $installed ? db_all(
        "SELECT p.id, p.reference, p.status, p.item_name, p.amount, p.created_at, m.code, m.app_name, e.proof_mime, e.proof_uploaded_at, $noticeColumns
         FROM mentor_eft_payments e JOIN mentor_purchases p ON p.id = e.purchase_id JOIN mentors m ON m.id = p.mentor_id
         ORDER BY " . ($noticesInstalled ? "CASE WHEN p.status = 'PENDING' AND e.seen_version < e.notice_version THEN 0 ELSE 1 END, " : '') .
         "CASE WHEN p.status = 'PENDING' AND e.proof_uploaded_at IS NOT NULL THEN 0
               WHEN p.status = 'PENDING' THEN 1 ELSE 2 END, COALESCE(e.proof_uploaded_at, p.created_at) DESC, p.id DESC LIMIT $limit OFFSET $offset"
    ) : [];
?>
  <div class="eft-queue-toolbar">
    <?php if ($noticesInstalled): $notices = mentor_eft_notices(); ?>
      <div class="eft-queue-notices">
        <span role="status" data-eft-summary><?= h(mentor_eft_notice_text($notices)) ?></span>
        <a href="super_eft.php" data-eft-refresh<?= array_sum($notices) ? '' : ' hidden' ?>>Refresh list</a>
      </div>
    <?php endif; ?>
    <a class="btn" href="?settings=1">Bank details &amp; payment settings</a>
  </div>
  <div class="card">
    <div class="table-wrap"><table>
      <thead><tr><th>Reference</th><th>Mentor</th><th>Purchase</th><th>Amount</th><th>Status</th></tr></thead>
      <tbody>
        <?php foreach ($transfers as $row): ?>
          <tr>
            <td>
              <code><?= h($row['reference']) ?></code>
              <div class="small muted"><?= h($row['created_at']) ?></div>
              <?php if ($row['proof_uploaded_at']): ?>
                <a class="btn btn-sm eft-row-action" href="?proof=<?= (int) $row['id'] ?>&amp;view=1" target="_blank" rel="noopener" data-open-proof
                  data-proof-reference="<?= h($row['reference']) ?>" data-proof-mime="<?= h($row['proof_mime']) ?>"
                  data-proof-review-url="?id=<?= (int) $row['id'] ?>">View proof</a>
                <noscript><a class="btn btn-sm eft-row-action" href="?id=<?= (int) $row['id'] ?>">Review transfer</a></noscript>
              <?php else: ?>
                <a class="btn btn-sm eft-row-action" href="?id=<?= (int) $row['id'] ?>">Review transfer</a>
              <?php endif; ?>
            </td>
            <td><?= h($row['app_name'] . ' · ' . $row['code']) ?></td>
            <td><?= h($row['item_name']) ?></td><td><?= money($row['amount']) ?></td>
            <td>
              <?php if ($row['status'] === 'PENDING' && (int) $row['seen_version'] < (int) $row['notice_version']): ?>
                <span class="badge eft-new"><?= $row['proof_uploaded_at'] ? 'New proof' : 'New purchase' ?></span>
              <?php else: ?>
                <span class="badge<?= $row['status'] === 'COMPLETE' ? ' ok' : '' ?>"><?= h(mentor_eft_status($row)) ?></span>
              <?php endif; ?>
            </td>
          </tr>
        <?php endforeach; if (!$transfers): ?><tr><td colspan="5" class="muted">No bank transfers yet.</td></tr><?php endif; ?>
      </tbody>
    </table></div>
    <?= pager_links($page, count($transfers), $limit) ?>
  </div>
<?php endif; ?>
<?php if (!$settings): ?>
  <dialog id="eft-proof" class="eft-proof-dialog" aria-labelledby="eft-proof-title">
    <header class="eft-dialog-header">
      <div>
        <h2 id="eft-proof-title">Proof of payment</h2>
        <p class="muted small" data-proof-reference></p>
      </div>
      <form method="dialog">
        <button class="btn" type="submit" autofocus>Close</button>
      </form>
    </header>
    <div class="eft-proof-stage" data-proof-stage></div>
    <footer class="eft-dialog-actions">
      <a class="btn" data-proof-review hidden>Review transfer</a>
      <a class="btn" data-proof-open target="_blank" rel="noopener">Open in new tab</a>
      <a class="btn" data-proof-download>Download proof</a>
    </footer>
  </dialog>
  <script src="<?= h(site_asset_url('assets/bank-proof-viewer.js')) ?>"></script>
<?php endif; ?>
<?php
admin_footer();
