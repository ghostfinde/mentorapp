<?php
/**
 * pay/payfast.php?ref=… → auto-submitting, signed form to PayFast (sandbox while PAYFAST_SANDBOX is on).
 *   MA-… student payments (opened in the app's WebView)
 *   MP-… mentor purchases from the platform (opened from the dashboard Billing page)
 */
require_once __DIR__ . '/../includes/site.php';
require_once __DIR__ . '/../api/lib/mentor_eft.php';
header('Cache-Control: no-store');

function pay_page_message(string $title, string $text, int $status = 200): void
{
    http_response_code($status);
    site_header($title, '', ['bare' => true]);
    echo '<main class="join"><div class="join-card"><h1>' . e($title) . '</h1><p>' . e($text) . '</p></div></main></body></html>';
    exit;
}

$ref = clean_str($_GET['ref'] ?? '', 40);
$isMentor = strpos($ref, 'MP-') === 0;
$p = null;
$mentor = null;
if ($ref !== '') {
    $p = db_one('SELECT * FROM ' . ($isMentor ? 'mentor_purchases' : 'payments') . ' WHERE reference = ?', [$ref]);
    $mentor = $p ? find_mentor((int) $p['mentor_id']) : null;
}
if (!$p || !$mentor) {
    pay_page_message('Payment not found', 'Go back and try again.', 404);
}
if ($p['status'] !== 'PENDING') {
    pay_page_message($p['status'] === 'COMPLETE' ? 'Already paid' : 'Payment closed', 'This payment is ' . strtolower($p['status']) . '.');
}
if ($isMentor && empty(mentor_eft_config()['payfast_enabled'])) {
    pay_page_message('PayFast unavailable', 'Open Billing & credits for available payment options.', 503);
}

$sandbox = (int) $p['sandbox'] === 1;
$acct = $isMentor ? payfast_platform_account() : payfast_account($mentor);
if ($sandbox !== $acct['sandbox']) {
    // Mode changed since the payment was created: keep the one it was created with.
    $acct = payfast_platform_account();
    $acct['sandbox'] = $sandbox;
}

if ($isMentor) {
    $email = $mentor['contact_email'] ?: '';
    $returnUrl = site_url('admin/billing.php?ref=' . rawurlencode($p['reference']));
    $cancelUrl = site_url('admin/billing.php?cancel=' . rawurlencode($p['reference']));
    $desc = 'MentorApp platform purchase for ' . $mentor['app_name'];
} else {
    $email = (string) db_val('SELECT u.email FROM students s JOIN users u ON u.id = s.user_id WHERE s.id = ?', [$p['student_id']]);
    $returnUrl = site_url('pay/return.php?ref=' . rawurlencode($p['reference']));
    $cancelUrl = site_url('pay/cancel.php?ref=' . rawurlencode($p['reference']));
    $desc = $mentor['app_name'] . ($p['kind'] === 'scan_pack' ? ' scan pack' : ' subscription');
}

// PayFast's documented field order (the signature depends on it).
$fields = [
    'merchant_id' => $acct['merchant_id'],
    'merchant_key' => $acct['merchant_key'],
    'return_url' => $returnUrl,
    'cancel_url' => $cancelUrl,
    'notify_url' => site_url('api/payments/payfast_itn.php'),
    'email_address' => filter_var($email, FILTER_VALIDATE_EMAIL) ? $email : '',
    'm_payment_id' => $p['reference'],
    'amount' => number_format((float) $p['amount'], 2, '.', ''),
    'item_name' => substr($p['item_name'], 0, 100),
    'item_description' => substr($desc, 0, 255),
    'custom_str1' => $mentor['code'],
];
$fields = array_filter($fields, function ($v) {
    return trim((string) $v) !== '';
});
$fields['signature'] = payfast_checkout_signature($fields, (string) $acct['passphrase']);
$action = payfast_process_url((bool) $acct['sandbox']);

site_header('Redirecting to PayFast…', '', ['bare' => true]);
?>
<main class="join">
  <div class="join-card">
    <h1>Secure payment</h1>
    <p><?= e($p['item_name']) ?> · <strong><?= e('R' . number_format((float) $p['amount'], 2)) ?></strong></p>
    <?php if ($acct['sandbox']): ?><p class="badge">TEST MODE · PayFast sandbox</p><?php endif; ?>
    <form id="pf" action="<?= e($action) ?>" method="post">
      <?php foreach ($fields as $k => $v): ?><input type="hidden" name="<?= e($k) ?>" value="<?= e(trim((string) $v)) ?>"><?php endforeach; ?>
      <button class="btn btn-primary btn-lg" type="submit">Continue to PayFast</button>
    </form>
    <p class="muted small">You are being redirected to PayFast. Card details are entered on PayFast's secure page.</p>
  </div>
</main>
<script>setTimeout(function () { document.getElementById('pf').submit(); }, 400);</script>
</body>
</html>
