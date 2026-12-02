<?php
/** Fixed-window rate limiting stored in the rate_limits table. */

/**
 * Records one hit for ($bucket, $key) in the current window.
 * Returns true when the caller is still within $limit hits per $windowSeconds.
 */
function rate_limit_hit(string $bucket, string $key, int $limit, int $windowSeconds): bool
{
    $window = (int) (floor(time() / $windowSeconds) * $windowSeconds);
    $key = substr($key, 0, 120);
    db_exec(
        'INSERT INTO rate_limits (bucket, k, window_start, hits) VALUES (?, ?, ?, 1) ON DUPLICATE KEY UPDATE hits = hits + 1',
        [$bucket, $key, $window]
    );
    $hits = (int) db_val('SELECT hits FROM rate_limits WHERE bucket = ? AND k = ? AND window_start = ?', [$bucket, $key, $window]);

    // Occasionally clean out windows older than two days.
    if (random_int(1, 200) === 1) {
        db_exec('DELETE FROM rate_limits WHERE window_start < ?', [time() - 2 * 86400]);
    }
    return $hits <= $limit;
}

/** Current hit count without recording a hit. */
function rate_limit_count(string $bucket, string $key, int $windowSeconds): int
{
    $window = (int) (floor(time() / $windowSeconds) * $windowSeconds);
    return (int) db_val('SELECT hits FROM rate_limits WHERE bucket = ? AND k = ? AND window_start = ?', [$bucket, substr($key, 0, 120), $window]);
}

/** API helper: throws RATE_LIMITED (429) when any of the keys is over the limit. */
function rate_limit_or_fail(string $bucket, array $keys, int $limit, int $windowSeconds, string $message = 'Too many attempts. Please wait a while and try again.'): void
{
    $okAll = true;
    foreach ($keys as $k) {
        if ($k === null || $k === '') {
            continue;
        }
        if (!rate_limit_hit($bucket, $k, $limit, $windowSeconds)) {
            $okAll = false;
        }
    }
    if (!$okAll) {
        fail('RATE_LIMITED', $message, 429);
    }
}
