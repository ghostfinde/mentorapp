<?php
/** Reference rate used to price South African checkout from a USD base. */

const CHECKOUT_FX_SETTING = 'checkout_usd_zar_rate';

function checkout_fx_usable_rate(array $data, int $timestamp): ?array
{
    $date = $data['date'] ?? '';
    $rate = is_numeric($data['rate'] ?? null) ? (float) $data['rate'] : 0.0;
    if (!is_string($date) || !preg_match('/\A[0-9]{4}-[0-9]{2}-[0-9]{2}\z/', $date)
        || $date < gmdate('Y-m-d', $timestamp - 7 * 86400) || $date > gmdate('Y-m-d', $timestamp)
        || !is_finite($rate) || $rate <= 0) {
        return null;
    }
    return ['rate' => $rate, 'date' => $date];
}

function checkout_fx_fetch(int $timestamp): ?array
{
    $curl = curl_init('https://api.frankfurter.dev/v2/rate/usd/zar');
    if ($curl === false) {
        return null;
    }
    curl_setopt_array($curl, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_CONNECTTIMEOUT_MS => 1500,
        CURLOPT_TIMEOUT_MS => 3000,
        CURLOPT_MAXFILESIZE => 8192,
        CURLOPT_HTTPHEADER => ['Accept: application/json'],
    ]);
    $body = curl_exec($curl);
    $status = curl_getinfo($curl, CURLINFO_RESPONSE_CODE);
    if ($status !== 200 || !is_string($body) || strlen($body) > 8192) {
        return null;
    }
    $data = json_decode($body, true);
    if (($data['base'] ?? null) !== 'USD' || ($data['quote'] ?? null) !== 'ZAR') {
        return null;
    }
    return checkout_fx_usable_rate($data, $timestamp);
}

function checkout_fx_read_cache(): array
{
    $cached = json_decode((string) db_val('SELECT v FROM platform_settings WHERE k = ?', [CHECKOUT_FX_SETTING]), true);
    return is_array($cached) ? $cached : [];
}

function checkout_usd_zar_rate(): ?array
{
    static $resolved = false, $rate = null;
    if ($resolved) {
        return $rate;
    }
    $resolved = true;
    $timestamp = time();
    $cached = checkout_fx_read_cache();
    $rate = checkout_fx_usable_rate($cached, $timestamp);
    if ((int) ($cached['refresh_after'] ?? 0) > $timestamp) {
        return $rate;
    }

    // One request refreshes the cache while concurrent checkouts use the last usable rate.
    $lock = CHECKOUT_FX_SETTING . '_' . md5(DB_NAME);
    if ((int) db_val('SELECT GET_LOCK(?, 0)', [$lock]) !== 1) {
        return $rate;
    }
    try {
        $cached = checkout_fx_read_cache();
        $rate = checkout_fx_usable_rate($cached, $timestamp);
        if ((int) ($cached['refresh_after'] ?? 0) > $timestamp) {
            return $rate;
        }
        $fresh = checkout_fx_fetch($timestamp);
        if ($fresh && (!$rate || $fresh['date'] >= $rate['date'])) {
            $rate = $fresh;
        }
        $cache = ($rate ?? []) + ['refresh_after' => $timestamp + ($fresh ? 6 * 3600 : 900)];
        setting_set(CHECKOUT_FX_SETTING, json_encode($cache, JSON_THROW_ON_ERROR));
        return $rate;
    } finally {
        db_val('SELECT RELEASE_LOCK(?)', [$lock]);
    }
}
