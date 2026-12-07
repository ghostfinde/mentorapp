<?php
/** Bank transfers for mentor purchases. Proof files stay in the database. */

const MENTOR_EFT_FIELDS = [
    'account_holder' => 'Account holder',
    'bank_name' => 'Bank',
    'account_number' => 'Account number',
    'branch_code' => 'Branch code',
    'account_type' => 'Account type',
    'whatsapp' => 'WhatsApp number for proof (optional)',
];
const MENTOR_EFT_PROOF_MAX = 2 * 1024 * 1024;
const MENTOR_EFT_PROOF_TYPES = ['application/pdf' => 'pdf', 'image/jpeg' => 'jpg', 'image/png' => 'png'];

function mentor_eft_config(): array
{
    $config = json_decode(setting_get('mentor_checkout', '{}'), true);
    return is_array($config) ? $config : [];
}

function mentor_eft_installed(): bool
{
    static $installed = null;
    return $installed ??= (bool) db_val(
        "SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'mentor_eft_payments'"
    );
}

function mentor_eft_notices_installed(): bool
{
    static $installed = null;
    return $installed ??= (int) db_val(
        "SELECT COUNT(*) FROM information_schema.columns
         WHERE table_schema = DATABASE() AND table_name = 'mentor_eft_payments'
           AND column_name IN ('notice_version', 'seen_version')"
    ) === 2;
}

function mentor_eft_notices(): array
{
    static $notices = null;
    if ($notices !== null) {
        return $notices;
    }
    $row = mentor_eft_notices_installed() ? db_one(
        "SELECT COUNT(CASE WHEN e.proof_uploaded_at IS NULL THEN 1 END) AS purchases,
                COUNT(CASE WHEN e.proof_uploaded_at IS NOT NULL THEN 1 END) AS proofs
         FROM mentor_eft_payments e JOIN mentor_purchases p ON p.id = e.purchase_id
         WHERE p.status = 'PENDING' AND e.seen_version < e.notice_version"
    ) : null;
    return $notices = ['purchases' => (int) ($row['purchases'] ?? 0), 'proofs' => (int) ($row['proofs'] ?? 0)];
}

function mentor_eft_mark_seen(int $purchaseId, int $version): void
{
    db_exec('UPDATE mentor_eft_payments SET seen_version = GREATEST(seen_version, ?) WHERE purchase_id = ?', [$version, $purchaseId]);
}

function mentor_eft_notice_text(array $notices): string
{
    $parts = [];
    if ($notices['purchases']) {
        $parts[] = $notices['purchases'] . ($notices['purchases'] === 1 ? ' new purchase' : ' new purchases');
    }
    if ($notices['proofs']) {
        $parts[] = $notices['proofs'] . ($notices['proofs'] === 1 ? ' new proof upload' : ' new proof uploads');
    }
    return $parts ? implode(' · ', $parts) : 'No new purchases or proof uploads';
}

function mentor_eft_bank_ready(array $config): bool
{
    foreach (['account_holder', 'bank_name', 'account_number', 'branch_code', 'account_type'] as $field) {
        if (empty($config[$field])) {
            return false;
        }
    }
    return true;
}

/** Returns a WhatsApp destination without the plus sign, blank, or null for invalid input. */
function mentor_eft_whatsapp(string $input): ?string
{
    $number = preg_replace('/[ ()-]+/', '', $input);
    if (in_array($number, ['', '+27', '27', '0027'], true)) {
        return '';
    }
    if (strpos($number, '00') === 0) {
        $number = '+' . substr($number, 2);
    }
    if (preg_match('/^0?([1-9][0-9]{8})$/D', $number, $local)) {
        return '27' . $local[1];
    }
    $number = strpos($number, '+') === 0 ? substr($number, 1) : $number;
    if (strpos($number, '27') === 0) {
        return preg_match('/^270?([1-9][0-9]{8})$/D', $number, $local) ? '27' . $local[1] : null;
    }
    return preg_match('/^[1-9][0-9]{7,14}$/D', $number) ? $number : null;
}

function mentor_eft_proof(array $file): array
{
    if (($file['error'] ?? UPLOAD_ERR_NO_FILE) !== UPLOAD_ERR_OK) {
        throw new DomainException('Choose a PDF, JPG or PNG proof of payment up to 2 MB.');
    }
    $path = $file['tmp_name'] ?? '';
    $size = (int) ($file['size'] ?? 0);
    if (!is_string($path) || !is_uploaded_file($path) || $size < 1 || $size > MENTOR_EFT_PROOF_MAX) {
        throw new DomainException('Choose a PDF, JPG or PNG proof of payment up to 2 MB.');
    }
    $mime = (new finfo(FILEINFO_MIME_TYPE))->file($path);
    $data = file_get_contents($path, false, null, 0, MENTOR_EFT_PROOF_MAX + 1);
    if (!isset(MENTOR_EFT_PROOF_TYPES[$mime]) || $data === false || strlen($data) !== $size
        || ($mime !== 'application/pdf' && @getimagesize($path) === false)) {
        throw new DomainException('Choose a valid PDF, JPG or PNG proof of payment.');
    }
    return [$mime, $data];
}

function mentor_eft_save_proof(int $mentorId, string $reference, array $proof): bool
{
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $purchase = db_one(
            "SELECT p.id FROM mentor_purchases p JOIN mentor_eft_payments e ON e.purchase_id = p.id
             WHERE p.mentor_id = ? AND p.reference = ? AND p.status IN ('PENDING', 'FAILED') AND p.credited_at IS NULL FOR UPDATE",
            [$mentorId, $reference]
        );
        if (!$purchase) {
            $pdo->rollBack();
            return false;
        }
        $noticeUpdate = mentor_eft_notices_installed() ? ', notice_version = notice_version + 1' : '';
        db_exec(
            "UPDATE mentor_eft_payments SET proof_mime = ?, proof_data = ?, proof_uploaded_at = ?, reviewed_by = NULL, reviewed_at = NULL, review_note = NULL$noticeUpdate WHERE purchase_id = ?",
            [$proof[0], $proof[1], now(), $purchase['id']]
        );
        db_exec("UPDATE mentor_purchases SET status = 'PENDING', updated_at = ? WHERE id = ?", [now(), $purchase['id']]);
        $pdo->commit();
        return true;
    } catch (Throwable $e) {
        $pdo->rollBack();
        throw $e;
    }
}

/** A super admin verifies the deposit before invoking approval. */
function mentor_eft_review(int $purchaseId, int $reviewerId, bool $approve, string $note): bool
{
    $pdo = db();
    $pdo->beginTransaction();
    try {
        $purchase = db_one(
            "SELECT p.* FROM mentor_purchases p JOIN mentor_eft_payments e ON e.purchase_id = p.id
             WHERE p.id = ? AND p.status IN ('PENDING', 'FAILED') AND p.credited_at IS NULL FOR UPDATE",
            [$purchaseId]
        );
        if (!$purchase) {
            $pdo->rollBack();
            return false;
        }
        if ($approve) {
            $mentor = find_mentor((int) $purchase['mentor_id']);
            if (!$mentor) {
                $pdo->rollBack();
                return false;
            }
            mentor_purchase_apply_credits($purchase, $mentor, $reviewerId);
            db_exec(
                "UPDATE mentor_purchases SET status = 'COMPLETE', amount_gross = amount, credited_at = ?, updated_at = ? WHERE id = ?",
                [now(), now(), $purchaseId]
            );
        } else {
            db_exec("UPDATE mentor_purchases SET status = 'FAILED', updated_at = ? WHERE id = ?", [now(), $purchaseId]);
        }
        db_exec(
            'UPDATE mentor_eft_payments SET reviewed_by = ?, reviewed_at = ?, review_note = ? WHERE purchase_id = ?',
            [$reviewerId, now(), $note !== '' ? $note : null, $purchaseId]
        );
        $pdo->commit();
        return true;
    } catch (Throwable $e) {
        $pdo->rollBack();
        throw $e;
    }
}

function mentor_eft_status(array $purchase): string
{
    return match ($purchase['status']) {
        'COMPLETE' => 'Approved',
        'FAILED' => 'Needs attention',
        'CANCELLED' => 'Cancelled',
        default => !empty($purchase['proof_uploaded_at']) ? 'Proof received' : 'Awaiting proof',
    };
}
