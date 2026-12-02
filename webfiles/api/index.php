<?php
/** GET api/ → health check. */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();

$db = false;
try {
    $db = (int) db_val('SELECT 1') === 1;
} catch (Throwable $e) {
    $db = false;
}
ok(['service' => 'MentorApp API', 'database' => $db, 'sandbox_payments' => (bool) PAYFAST_SANDBOX, 'time' => now()]);
