<?php
/**
 * PayFast ITN (server-to-server notify_url). Always answers HTTP 200.
 * Handles student payments (payments table, "MA-…") and mentor purchases from the platform (mentor_purchases, "MP-…").
 * Checks: signature, source IP (live only), merchant, amount matches, PayFast validate call.
 * Crediting is idempotent (row lock + credited_at, credited once).
 */
require_once __DIR__ . '/../lib/bootstrap.php';

header('Content-Type: text/plain');
http_response_code(200);
ini_set('display_errors', '0');

function itn_done(string $msg, ?string $table = null, ?int $id = null): void
{
    if ($table && $id) {
        try {
            db_exec("UPDATE $table SET itn_error = ?, updated_at = ? WHERE id = ? AND credited_at IS NULL", [substr($msg, 0, 255), now(), $id]);
        } catch (Throwable $e) {
        }
    }
    if ($msg !== 'OK') {
        error_log('PayFast ITN: ' . $msg);
    }
    echo $msg === 'OK' ? 'OK' : 'ERR';
    exit;
}

try {
    if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST' || empty($_POST)) {
        itn_done('No ITN data');
    }
    $post = $_POST; // keep PayFast's field order
    $ref = (string) ($post['m_payment_id'] ?? '');

    if (strpos($ref, 'MP-') === 0) {
        $table = 'mentor_purchases';
        $row = db_one('SELECT * FROM mentor_purchases WHERE reference = ?', [$ref]);
        $acct = payfast_platform_account();
    } else {
        $table = 'payments';
        $row = db_one('SELECT * FROM payments WHERE reference = ?', [$ref]);
        $mentor = $row ? find_mentor((int) $row['mentor_id']) : null;
        if ($row && !$mentor) {
            itn_done('Mentor missing', $table, (int) $row['id']);
        }
        $acct = $mentor ? payfast_account($mentor) : payfast_platform_account();
    }
    if (!$row) {
        itn_done('Unknown m_payment_id ' . $ref);
    }
    $id = (int) $row['id'];
    $sandbox = (int) $row['sandbox'] === 1;

    db_exec("UPDATE $table SET itn_payload = ?, updated_at = ? WHERE id = ?", [substr(json_encode($post), 0, 60000), now(), $id]);

    if (!payfast_itn_signature_valid($post, $acct['passphrase'])) {
        itn_done('Bad signature', $table, $id);
    }
    if (!$sandbox && !payfast_itn_ip_valid()) {
        itn_done('ITN from unexpected IP ' . ($_SERVER['REMOTE_ADDR'] ?? ''), $table, $id);
    }
    if (isset($post['merchant_id']) && (string) $post['merchant_id'] !== (string) $acct['merchant_id']) {
        itn_done('Merchant mismatch', $table, $id);
    }
    if (!payfast_amount_matches($row['amount'], $post['amount_gross'] ?? -1)) {
        itn_done('Amount mismatch: expected ' . $row['amount'] . ' got ' . ($post['amount_gross'] ?? '?'), $table, $id);
    }
    if (!payfast_itn_server_confirm(payfast_itn_param_string($post), $sandbox)) {
        itn_done('PayFast validate did not return VALID', $table, $id);
    }

    $status = strtoupper((string) ($post['payment_status'] ?? ''));
    if ($status === 'COMPLETE') {
        if ($table === 'mentor_purchases') {
            mentor_purchase_complete($id, $post);
        } else {
            payment_complete($id, $post);
        }
        itn_done('OK');
    }
    if ($status === 'FAILED' || $status === 'CANCELLED') {
        db_exec("UPDATE $table SET status = ?, pf_status = ?, pf_payment_id = ?, updated_at = ? WHERE id = ? AND status <> 'COMPLETE'",
            [$status, $status, substr((string) ($post['pf_payment_id'] ?? ''), 0, 40), now(), $id]);
        itn_done('OK');
    }
    db_exec("UPDATE $table SET pf_status = ?, updated_at = ? WHERE id = ?", [substr($status, 0, 20), now(), $id]);
    itn_done('OK');
} catch (Throwable $e) {
    error_log('PayFast ITN exception: ' . $e->getMessage());
    echo 'ERR';
}
