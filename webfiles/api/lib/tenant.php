<?php
/** Mentor branding/config and scanner strategies. */

require_once __DIR__ . '/mentor_eft.php';

const SKINS = [
    'midnight' => ['name' => 'Midnight', 'primary' => '#3B82F6', 'background' => '#0B1220', 'card' => '#141E30', 'text2' => '#9FB3D1'],
    'neon' => ['name' => 'Neon', 'primary' => '#00E5FF', 'background' => '#05070D', 'card' => '#0D1520', 'text2' => '#7FDBFF'],
    'glass' => ['name' => 'Glass', 'primary' => '#A78BFA', 'background' => '#0E0B1A', 'card' => '#1B1530', 'text2' => '#C4B5FD'],
    'royal' => ['name' => 'Royal Gold', 'primary' => '#F5B700', 'background' => '#0A0906', 'card' => '#1A170E', 'text2' => '#E8CF8A'],
    'carbon' => ['name' => 'Carbon', 'primary' => '#22C55E', 'background' => '#0C0C0C', 'card' => '#171717', 'text2' => '#A3A3A3'],
];

const DEFAULT_DISCLAIMER = 'Trading forex and CFDs carries a high level of risk and may not be suitable for all investors. Nothing in this app is financial advice. Past performance does not guarantee future results.';

/** Inserts the mentor_strategies rows for every built-in strategy the mentor does not have yet. */
function mentor_sync_builtin_strategies(int $mentorId): void
{
    db_exec(
        'INSERT IGNORE INTO mentor_strategies (mentor_id, skey, is_builtin, enabled, sort_order, updated_at)
         SELECT ?, s.skey, 1, 1, s.sort_order, ? FROM strategies s',
        [$mentorId, now()]
    );
}

/**
 * All of a mentor's strategies (built-in merged with overrides, plus custom), in display order.
 * Each: key, name, emoji, tagline, prompt, enabled, is_builtin, overridden, id.
 */
function mentor_strategies(int $mentorId, bool $enabledOnly = false): array
{
    $rows = db_all(
        'SELECT ms.id, ms.skey, ms.is_builtin, ms.enabled, ms.sort_order, ms.name AS o_name, ms.emoji AS o_emoji,
                ms.tagline AS o_tagline, ms.prompt_override, s.name AS b_name, s.emoji AS b_emoji, s.tagline AS b_tagline, s.prompt AS b_prompt
         FROM mentor_strategies ms LEFT JOIN strategies s ON s.skey = ms.skey AND ms.is_builtin = 1
         WHERE ms.mentor_id = ?' . ($enabledOnly ? ' AND ms.enabled = 1' : '') . '
         ORDER BY ms.sort_order ASC, ms.id ASC',
        [$mentorId]
    );
    $out = [];
    foreach ($rows as $r) {
        if ((int) $r['is_builtin'] === 1 && $r['b_prompt'] === null) {
            continue; // built-in that no longer exists
        }
        $override = trim((string) $r['prompt_override']);
        $prompt = $override !== '' ? $override : (string) $r['b_prompt'];
        if ($prompt === '') {
            continue;
        }
        $out[] = [
            'id' => (int) $r['id'],
            'key' => $r['skey'],
            'name' => ($r['o_name'] !== null && $r['o_name'] !== '') ? $r['o_name'] : (string) $r['b_name'],
            'emoji' => ($r['o_emoji'] !== null && $r['o_emoji'] !== '') ? $r['o_emoji'] : (string) $r['b_emoji'],
            'tagline' => ($r['o_tagline'] !== null && $r['o_tagline'] !== '') ? $r['o_tagline'] : (string) $r['b_tagline'],
            'prompt' => $prompt,
            'enabled' => (int) $r['enabled'] === 1,
            'is_builtin' => (int) $r['is_builtin'] === 1,
            'overridden' => $override !== '',
            'sort_order' => (int) $r['sort_order'],
        ];
    }
    return $out;
}

/** The strategy to scan with (mentor's enabled strategy; falls back to the built-in default). */
function mentor_strategy_for_scan(int $mentorId, string $key): ?array
{
    foreach (mentor_strategies($mentorId, true) as $s) {
        if ($s['key'] === $key) {
            return $s;
        }
    }
    // Not configured for this mentor (or disabled): use a built-in if the key is one.
    $b = db_one('SELECT skey, name, emoji, tagline, prompt FROM strategies WHERE skey = ?', [$key]);
    if ($b) {
        $ms = db_one('SELECT enabled FROM mentor_strategies WHERE mentor_id = ? AND skey = ?', [$mentorId, $key]);
        if ($ms && (int) $ms['enabled'] === 0) {
            return null;
        }
        return ['key' => $b['skey'], 'name' => $b['name'], 'emoji' => $b['emoji'], 'tagline' => $b['tagline'], 'prompt' => $b['prompt']];
    }
    return null;
}

/** The tenant object for GET tenant/config.php. */
function tenant_config(array $m, bool $supportsUsd = false): array
{
    $mid = (int) $m['id'];

    $strategies = [];
    foreach (mentor_strategies($mid, true) as $s) {
        $strategies[] = ['key' => $s['key'], 'name' => $s['name'], 'emoji' => $s['emoji'], 'tagline' => $s['tagline']];
    }

    $brokers = [];
    foreach (db_all('SELECT name, url, logo_url, note FROM broker_links WHERE mentor_id = ? ORDER BY sort_order, id', [$mid]) as $b) {
        $brokers[] = ['name' => $b['name'], 'url' => $b['url'], 'logo_url' => upload_url($b['logo_url']), 'note' => $b['note']];
    }

    $packs = [];
    $storedPacks = db_all('SELECT id, name, scans, price_zar, price_usd, popular FROM scan_packs WHERE mentor_id = ? AND active = 1 ORDER BY sort_order, id', [$mid]);
    $payfastEnabled = !empty(mentor_eft_config()['payfast_enabled']);
    $localCheckout = $payfastEnabled;
    $usdCheckout = false;
    if (array_filter(array_column($storedPacks, 'price_usd'))) {
        require_once __DIR__ . '/student_commerce.php';
        if (student_commerce_installed()) {
            $config = scan_checkout_config($mid);
            $localCheckout = $localCheckout || scan_checkout_currency_methods($config, 'ZAR');
            $usdCheckout = $supportsUsd && scan_checkout_currency_methods($config, 'USD');
        }
    }
    foreach ($storedPacks as $pack) {
        $usdBase = (float) $pack['price_usd'] > 0;
        $zar = $usdBase ? ($localCheckout ? student_checkout_price($pack, 'ZAR') : null) : $pack['price_zar'];
        $usd = $usdBase && $usdCheckout ? $pack['price_usd'] : null;
        if ($zar === null && $usd === null) {
            continue;
        }
        $packs[] = [
            'id' => (string) $pack['id'], 'name' => $pack['name'], 'scans' => (int) $pack['scans'],
            'price_zar' => $zar === null ? null : (float) $zar, 'price_usd' => $usd,
            'popular' => (int) $pack['popular'] === 1,
        ];
    }

    $plans = [];
    foreach (db_all('SELECT id, name, days, price_zar, description FROM subscription_plans WHERE mentor_id = ? AND active = 1 ORDER BY sort_order, price_zar', [$mid]) as $p) {
        $plans[] = ['id' => (string) $p['id'], 'name' => $p['name'], 'days' => (int) $p['days'], 'price_zar' => (float) $p['price_zar'], 'description' => $p['description']];
    }

    $skin = array_key_exists($m['skin'], SKINS) ? $m['skin'] : 'midnight';

    return [
        'mentor_id' => $mid,
        'code' => $m['code'],
        'app_name' => $m['app_name'],
        'tagline' => $m['tagline'],
        'logo_url' => upload_url($m['logo_path']),
        'splash_url' => upload_url($m['splash_path']),
        'skin' => $skin,
        'accent_color' => is_hex_color($m['accent_color']) ? $m['accent_color'] : null,
        'background_color' => is_hex_color($m['background_color']) ? $m['background_color'] : null,
        'modules' => [
            'scanner' => (int) $m['mod_scanner'] === 1,
            'bot' => (int) $m['mod_bot'] === 1,
            'signals' => (int) $m['mod_signals'] === 1,
            'education' => (int) $m['mod_education'] === 1,
            'news' => (int) $m['mod_news'] === 1,
        ],
        'scanner_name' => $m['scanner_name'] ?: 'AI Chart Scanner',
        'strategies' => $strategies,
        'broker_links' => $brokers,
        'support_whatsapp' => $m['support_whatsapp'] ?: null,
        'support_telegram' => $m['support_telegram'] ?? null,
        'support_discord' => $m['support_discord'] ?? null,
        // Mentors without their own support address fall back to the platform's support mailbox.
        'support_email' => $m['support_email'] ?: SUPPORT_EMAIL,
        'disclaimer' => trim((string) $m['disclaimer']) !== '' ? $m['disclaimer'] : DEFAULT_DISCLAIMER,
        'scan_packs' => $packs,
        'subscription_plans' => $plans,
        'payfast_checkout_enabled' => $payfastEnabled,
        'free_scans' => (int) $m['free_scans'],
        'layout' => mentor_layout($m) + [
            'background_image_url' => upload_url(mentor_background_image_path($m)),
            'centre_image_url' => upload_url(mentor_centre_image_path($m)),
        ],
        'updated_at' => $m['updated_at'],
    ];
}

/** Bumps updated_at so apps refresh their cached config. */
function mentor_touch(int $mentorId): void
{
    db_exec('UPDATE mentors SET updated_at = ? WHERE id = ?', [now(), $mentorId]);
}
