<?php
/** PayFast cancel_url. Marks a still-pending payment as CANCELLED (a later COMPLETE ITN still wins). */
require_once __DIR__ . '/../includes/site.php';
header('Cache-Control: no-store');

$ref = clean_str($_GET['ref'] ?? '', 40);
if ($ref !== '') {
    db_exec("UPDATE payments SET status = 'CANCELLED', updated_at = ? WHERE reference = ? AND status = 'PENDING' AND credited_at IS NULL", [now(), $ref]);
}
site_header('Payment cancelled', '', ['bare' => true]);
?>
<main class="join">
  <div class="join-card">
    <h1>Payment cancelled</h1>
    <p>No money was taken. You can return to the app and try again any time.</p>
  </div>
</main>
</body>
</html>
