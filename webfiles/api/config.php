<?php
/**
 * Loads api/config.local.php and defines every setting as a constant with a safe default.
 */

if (defined('MA_CONFIG_LOADED')) {
    return;
}
define('MA_CONFIG_LOADED', true);

$__local = [];
$__localFile = __DIR__ . '/config.local.php';
if (is_file($__localFile)) {
    $__loaded = require $__localFile;
    if (is_array($__loaded)) {
        $__local = $__loaded;
    }
}

$__defaults = [
    'DB_HOST' => 'localhost',
    'DB_NAME' => 'mentorapp',
    'DB_USER' => 'root',
    'DB_PASS' => '',
    'DB_TZ_OFFSET' => '+02:00',
    'TIMEZONE' => 'Africa/Johannesburg',
    'SITE_URL' => 'https://mentorapp.co.za',
    'APP_KEY' => '',
    'PAYFAST_SANDBOX' => true,
    'PAYFAST_MERCHANT_ID' => '10000100',
    'PAYFAST_MERCHANT_KEY' => '46f0cd694581a',
    'PAYFAST_PASSPHRASE' => '',
    // When true (later), a mentor with payfast_live=1 and own merchant details is paid directly.
    'PAYFAST_ALLOW_MENTOR_ACCOUNTS' => false,
    'GEMINI_API_KEY' => getenv('GEMINI_API_KEY') ?: '',
    'GEMINI_MODEL' => 'gemini-2.5-flash-lite',
    'GEMINI_FALLBACK_MODEL' => 'gemini-flash-lite-latest',
    'GEMINI_TIMEOUT' => 60,
    'MAIL_FROM' => 'support@mentorapp.co.za',
    'SUPPORT_EMAIL' => 'support@mentorapp.co.za',
    'AI_TUTOR_DAILY_LIMIT' => 30,
    'AI_NARRATE_DAILY_LIMIT' => 40,
    'UPLOAD_MAX_BYTES' => 3 * 1024 * 1024,
    'SCAN_IMAGE_MAX_BYTES' => 6 * 1024 * 1024,
    'TOKEN_TTL_DAYS' => 90,
    'REDEEM_LIMIT_PER_HOUR' => 10,
    'AUTH_LIMIT_PER_15MIN' => 10,      // per email / device
    'AUTH_IP_LIMIT_PER_15MIN' => 60,   // per IP (students may share one network)
    'REDEEM_IP_LIMIT_PER_HOUR' => 150,
    'DEBUG' => false,
];

foreach ($__defaults as $__k => $__v) {
    if (!defined($__k)) {
        define($__k, array_key_exists($__k, $__local) ? $__local[$__k] : $__v);
    }
}
unset($__local, $__localFile, $__loaded, $__defaults, $__k, $__v);

date_default_timezone_set(TIMEZONE);

/** Filesystem root of the website (the folder holding index.php). */
define('WEB_ROOT', dirname(__DIR__));
define('UPLOADS_DIR', WEB_ROOT . '/uploads');
