<?php
/**
 * Legacy trading API (Retrofit, api/ApiService.kt):
 *   ?endpoint=validate_license|get_symbols|check_app_version|get_product_details|get_product_by_apicode|get_product_by_id|get_product_images
 * Errors are HTTP 200 with { success:false, error:"<human message>" } because Retrofit drops error bodies.
 */
require_once __DIR__ . '/lib/bootstrap.php';
api_start();

function legacy_fail(string $message, array $extra = []): void
{
    json_out(array_merge(['success' => false, 'error' => $message, 'message' => $message], $extra), 200);
}

/** Resolves a product from licenseKey/license_key, api_code or product_id. */
function legacy_product(?int $scope, bool $allowLicense = true): array
{
    $lk = clean_str($_GET['licenseKey'] ?? ($_GET['license_key'] ?? ''), 64);
    if ($allowLicense && $lk !== '') {
        $r = license_lookup($lk, $scope);
        if (!$r['license']) {
            legacy_fail('Invalid license key');
        }
        if ($r['status'] === 'revoked') {
            legacy_fail('This license has been revoked');
        }
        $p = product_find_by_id((int) $r['license']['product_id'], null);
        if (!$p) {
            legacy_fail('Product not found');
        }
        return $p;
    }
    $api = clean_str($_GET['api_code'] ?? '', 40);
    if ($api !== '') {
        $p = product_find_by_api_code($api, $scope);
        if (!$p) {
            legacy_fail('Product not found');
        }
        return $p;
    }
    $pid = (int) ($_GET['product_id'] ?? 0);
    if ($pid > 0) {
        $p = product_find_by_id($pid, $scope);
        if (!$p) {
            legacy_fail('Product not found');
        }
        return $p;
    }
    legacy_fail('Missing licenseKey, api_code or product_id');
    return [];
}

$endpoint = clean_str($_GET['endpoint'] ?? '', 40);
$scope = legacy_mentor_scope();

switch ($endpoint) {
    case 'validate_license':
        rate_limit_or_fail('license', ['ip:' . client_ip()], 300, 900, 'Too many licence checks. Please wait a few minutes.');
        $key = clean_str($_GET['licenseKey'] ?? ($_GET['license_key'] ?? ''), 64);
        $deviceId = clean_str($_GET['device_id'] ?? (request_header('X-Device-Id') ?? ''), 64);
        if ($key === '') {
            legacy_fail('License key is required');
        }
        $r = license_lookup($key, $scope);
        $l = $r['license'];
        if (!$l) {
            legacy_fail($scope !== null ? 'This license key is not valid for your mentor' : 'Invalid license key');
        }
        if ($r['status'] === 'revoked') {
            legacy_fail('This license has been revoked');
        }
        if ($r['status'] === 'expired') {
            legacy_fail('License expired on ' . $l['expires_at'], ['expiryDate' => $l['expires_at']]);
        }
        if ((int) $l['product_active'] !== 1) {
            legacy_fail('This product is no longer available');
        }
        if (valid_device_id($deviceId)) {
            $known = db_val('SELECT id FROM license_devices WHERE license_id = ? AND device_id = ?', [$l['id'], $deviceId]);
            if ($known) {
                db_exec('UPDATE license_devices SET last_seen = ? WHERE id = ?', [now(), $known]);
            } else {
                $used = (int) db_val('SELECT COUNT(*) FROM license_devices WHERE license_id = ?', [$l['id']]);
                if ($used >= max(1, (int) $l['device_limit'])) {
                    legacy_fail('Device limit reached for this license (' . (int) $l['device_limit'] . ' device' . ((int) $l['device_limit'] === 1 ? '' : 's') . '). Ask your mentor to reset it.');
                }
                db_exec('INSERT IGNORE INTO license_devices (license_id, device_id, first_seen, last_seen) VALUES (?, ?, ?, ?)', [$l['id'], $deviceId, now(), now()]);
            }
        }
        $devicesUsed = (int) db_val('SELECT COUNT(*) FROM license_devices WHERE license_id = ?', [$l['id']]);

        $requiresSub = (int) $l['requires_subscription'] === 1;
        $subActive = null;
        if ($requiresSub) {
            $subActive = false;
            if (valid_device_id($deviceId)) {
                $st = db_one('SELECT * FROM students WHERE mentor_id = ? AND device_id = ?', [$l['mentor_id'], $deviceId]);
                $u = auth_user();
                if (!$st && $u) {
                    $st = db_one('SELECT * FROM students WHERE mentor_id = ? AND user_id = ?', [$l['mentor_id'], $u['id']]);
                }
                $subActive = $st ? student_subscription($st) !== null : false;
            }
        }
        $mentor = find_mentor((int) $l['mentor_id']);
        ok([
            'license_id' => (int) $l['id'],
            'product_id' => (int) $l['product_id'],
            'productName' => $l['product_name'],
            'expiryDate' => $l['expires_at'],
            'device_limit' => (int) $l['device_limit'],
            'devices_used' => $devicesUsed,
            'api_code' => $l['api_code'],
            'user_name' => $l['user_name'],
            'user_email' => $l['user_email'],
            'product_image' => upload_url($l['image_path']),
            'product_logo' => upload_url($l['logo_path']),
            'product_description' => $l['product_description'],
            'platform' => $l['platform'],
            'requires_subscription' => $requiresSub,
            'subscription_active' => $subActive,
            'license_type' => $requiresSub ? 'subscription' : 'perpetual',
            'mentor_code' => $mentor ? $mentor['code'] : null,
        ]);
        break;

    case 'get_symbols':
        $p = legacy_product($scope);
        ok(['symbols' => product_symbols_json((int) $p['id'])]);
        break;

    case 'check_app_version':
        $currentCode = (int) ($_GET['current_version_code'] ?? 0);
        $latestCode = (int) setting_get('latest_version_code', '1');
        $minCode = (int) setting_get('minimum_version_code', '1');
        $play = setting_get('play_store_url', '');
        $apk = setting_get('apk_url', '');
        ok([
            'update_available' => $currentCode > 0 && $currentCode < $latestCode,
            'latest_version' => setting_get('latest_version', '1.0.0'),
            'latest_version_code' => $latestCode,
            'download_url' => $apk !== '' ? $apk : ($play !== '' ? $play : null),
            'play_store_url' => $play !== '' ? $play : null,
            'release_notes' => setting_get('release_notes', ''),
            'is_force_update' => $currentCode > 0 && $currentCode < $minCode,
            'minimum_version_code' => $minCode,
        ]);
        break;

    case 'get_product_details':
        json_out(product_details_json(legacy_product($scope)));
        break;

    case 'get_product_by_apicode':
        if (clean_str($_GET['api_code'] ?? '', 40) === '') {
            legacy_fail('api_code is required');
        }
        json_out(product_details_json(legacy_product($scope, false)));
        break;

    case 'get_product_by_id':
        if ((int) ($_GET['product_id'] ?? 0) <= 0) {
            legacy_fail('product_id is required');
        }
        json_out(product_details_json(legacy_product($scope, false)));
        break;

    case 'get_product_images':
        json_out(product_images_json(legacy_product($scope)));
        break;

    default:
        legacy_fail('Unknown endpoint');
}
