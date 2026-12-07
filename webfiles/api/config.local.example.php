<?php
/**
 * MentorApp local configuration.
 *
 * Copy this file to config.local.php (same folder) and fill in the values.
 * config.local.php is NOT committed to git and is blocked from web access.
 */
return [
    // ── Database (cPanel > MySQL Databases) ─────────────────────────────────
    'DB_HOST' => 'localhost',
    'DB_NAME' => 'cpaneluser_mentorapp',
    'DB_USER' => 'cpaneluser_mentor',
    'DB_PASS' => 'change-me',

    // ── Site ────────────────────────────────────────────────────────────────
    // Public URL with NO trailing slash.
    'SITE_URL' => 'https://mentorapp.co.za',

    // 64 random hex characters. Encrypts mentors' Gemini keys (AES-256-GCM).
    // Generate once (e.g. https://www.random.org/strings or `openssl rand -hex 32`)
    // and NEVER change it afterwards, or stored Gemini keys can no longer be decrypted.
    'APP_KEY' => '',

    // ── Platform AI ────────────────────────────────────────────────────────
    // Shared server-side Gemini key for scans and AI helpers. Keep it private.
    // 'GEMINI_API_KEY' => '', // Set here or as a server environment variable.

    // ── PayFast ─────────────────────────────────────────────────────────────
    // Sandbox for every mentor for now. These are PayFast's public sandbox test
    // merchant credentials. If you use your OWN sandbox account
    // (https://sandbox.payfast.co.za), put its merchant id/key here and set the
    // passphrase to exactly what you configured under Settings > Security on that
    // sandbox account. Leave the passphrase empty ('') if none is configured.
    'PAYFAST_SANDBOX' => true,
    'PAYFAST_MERCHANT_ID' => '10000100',
    'PAYFAST_MERCHANT_KEY' => '46f0cd694581a',
    'PAYFAST_PASSPHRASE' => 'jt7NOE43FZPn',

    // ── Mail (password notices; optional) ──────────────────────────────────
    'MAIL_FROM' => 'support@mentorapp.co.za',      // sender of platform emails
    'SUPPORT_EMAIL' => 'support@mentorapp.co.za',  // shown on the site, legal pages and as mentors' default support email

    // ── Limits ─────────────────────────────────────────────────────────────
    'AI_TUTOR_DAILY_LIMIT' => 30,     // tutor questions per student per day
    'AI_NARRATE_DAILY_LIMIT' => 40,   // narrations per student per day

    // Set to true only while debugging; shows PHP errors in responses.
    'DEBUG' => false,
];
