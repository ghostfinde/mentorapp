<?php
/** GET tenant/config.php?code=XXXX → the mentor's branding and store config. */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

// ?code= wins here: the app may still carry the previous mentor's header while joining a new one.
$code = normalise_mentor_code($_GET['code'] ?? '');
if ($code === '') {
    $code = request_mentor_code();
}
if ($code === '') {
    fail('INVALID_CODE', 'Enter the code your mentor gave you.', 404);
}
$m = find_mentor_by_code($code);
if (!$m) {
    fail('INVALID_CODE', 'That mentor code was not found.', 404);
}
if ($m['status'] !== 'active') {
    fail('MENTOR_INACTIVE', "This mentor's app is not active right now. Ask your mentor for a new code.", 403);
}
ok(['tenant' => tenant_config($m, input_bool('supports_usd'))]);
