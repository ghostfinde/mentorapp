<?php
/** PayFast return_url. Nothing is credited here — only the ITN credits. */
require_once __DIR__ . '/../includes/site.php';
header('Cache-Control: no-store');

$ref = clean_str($_GET['ref'] ?? '', 40);
$p = $ref !== '' ? db_one('SELECT status, item_name FROM payments WHERE reference = ?', [$ref]) : null;
site_header('Payment received', '', ['bare' => true]);
?>
<main class="join">
  <div class="join-card">
    <?php if ($p && $p['status'] === 'COMPLETE'): ?>
      <h1>Payment confirmed &#10003;</h1>
      <p><?= e($p['item_name']) ?> is active. You can return to the app.</p>
    <?php else: ?>
      <h1>Thank you!</h1>
      <p>We're confirming your payment with PayFast. Return to the app — your purchase appears automatically within a minute.</p>
    <?php endif; ?>
    <?php if ($ref !== ''): ?><p class="muted small">Reference: <?= e($ref) ?></p><?php endif; ?>
  </div>
</main>
</body>
</html>
