<?php
/** AES-256-GCM encryption for secrets at rest (mentors' Gemini keys). */

function crypto_key(): string
{
    $k = (string) APP_KEY;
    if (strlen($k) < 32) {
        throw new RuntimeException('APP_KEY is not set in api/config.local.php (needs 64 hex characters).');
    }
    // Derive a fixed 32-byte key from whatever APP_KEY holds.
    return hash('sha256', 'mentorapp-v1|' . $k, true);
}

/** Returns "v1:" + base64(iv | tag | ciphertext). */
function encrypt_secret(string $plain): string
{
    $iv = random_bytes(12);
    $tag = '';
    $cipher = openssl_encrypt($plain, 'aes-256-gcm', crypto_key(), OPENSSL_RAW_DATA, $iv, $tag, '', 16);
    if ($cipher === false) {
        throw new RuntimeException('Encryption failed.');
    }
    return 'v1:' . base64_encode($iv . $tag . $cipher);
}

/** Decrypts encrypt_secret() output; null when empty or tampered. */
function decrypt_secret(?string $stored): ?string
{
    if ($stored === null || $stored === '' || strpos($stored, 'v1:') !== 0) {
        return null;
    }
    $raw = base64_decode(substr($stored, 3), true);
    if ($raw === false || strlen($raw) < 29) {
        return null;
    }
    $iv = substr($raw, 0, 12);
    $tag = substr($raw, 12, 16);
    $cipher = substr($raw, 28);
    $plain = openssl_decrypt($cipher, 'aes-256-gcm', crypto_key(), OPENSSL_RAW_DATA, $iv, $tag);
    return $plain === false ? null : $plain;
}
