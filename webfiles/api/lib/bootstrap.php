<?php
/** Loads config and every library. Include this first from any PHP entry point. */

require_once __DIR__ . '/../config.php';
require_once __DIR__ . '/db.php';
require_once __DIR__ . '/util.php';
require_once __DIR__ . '/response.php';
require_once __DIR__ . '/crypto.php';
require_once __DIR__ . '/ratelimit.php';
require_once __DIR__ . '/auth.php';
require_once __DIR__ . '/identity.php';
require_once __DIR__ . '/tenant.php';
require_once __DIR__ . '/layout.php';
require_once __DIR__ . '/gemini.php';
require_once __DIR__ . '/payfast.php';
require_once __DIR__ . '/uploads.php';
require_once __DIR__ . '/messages.php';
require_once __DIR__ . '/products.php';
require_once __DIR__ . '/community.php';
require_once __DIR__ . '/credits.php';
require_once __DIR__ . '/copier.php';

/** Entry for JSON API scripts. */
function api_start(): void
{
    api_init();
}
