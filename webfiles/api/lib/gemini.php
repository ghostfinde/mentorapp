<?php
/** Google Gemini generateContent client for MentorApp. */

const PLATFORM_GEMINI_KEY_SETTING = 'gemini_api_key_encrypted';

function platform_gemini_saved_key(): ?string
{
    $encrypted = setting_get(PLATFORM_GEMINI_KEY_SETTING);
    if ($encrypted === '') {
        return null;
    }
    try {
        return decrypt_secret($encrypted);
    } catch (Throwable $e) {
        error_log('Unable to decrypt the platform Gemini API key.');
        return null;
    }
}

function platform_gemini_key(): ?string
{
    $saved = platform_gemini_saved_key();
    if ($saved !== null) {
        return $saved;
    }

    $configured = defined('GEMINI_API_KEY') ? trim((string) GEMINI_API_KEY) : '';
    if ($configured === '') {
        $configured = trim((string) getenv('GEMINI_API_KEY'));
    }
    return $configured !== '' ? $configured : null;
}

/** A previously configured mentor key, used during the platform-key rollout. */
function mentor_gemini_key(array $mentor): ?string
{
    try {
        $k = decrypt_secret($mentor['gemini_key_enc'] ?? null);
    } catch (Throwable $e) {
        error_log('Gemini key decrypt failed: ' . $e->getMessage());
        return null;
    }
    return ($k !== null && trim($k) !== '') ? trim($k) : null;
}

/** Raw HTTP call. Returns [httpStatus, decodedJson|null, rawBody, curlError]. */
function gemini_http(string $model, string $apiKey, array $payload, int $timeout): array
{
    $url = 'https://generativelanguage.googleapis.com/v1beta/models/' . rawurlencode($model) . ':generateContent';
    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_POST => true,
        CURLOPT_HTTPHEADER => ['Content-Type: application/json', 'x-goog-api-key: ' . $apiKey],
        CURLOPT_POSTFIELDS => json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE),
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_CONNECTTIMEOUT => 15,
        CURLOPT_TIMEOUT => $timeout,
        CURLOPT_SSL_VERIFYPEER => true,
    ]);
    $raw = curl_exec($ch);
    $err = curl_error($ch);
    $status = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
    curl_close($ch);
    if ($raw === false) {
        return [0, null, '', $err];
    }
    $json = json_decode($raw, true);
    return [$status, is_array($json) ? $json : null, (string) $raw, $err];
}

/**
 * Calls Gemini and returns:
 *   ['ok' => true, 'text' => string, 'model' => string, 'finish' => string, 'usage' => [prompt, output, total]]
 *   ['ok' => false, 'code' => MENTOR_KEY_LIMIT|MENTOR_KEY_INVALID|AI_TRUNCATED|AI_ERROR|AI_UNREACHABLE, 'message' => string, 'model' => string, 'status' => int]
 *
 * $opts: system (string), parts (array of Gemini parts), json (bool), max_tokens (int), temperature (float)
 */
function gemini_generate(array $mentor, array $opts): array
{
    $platformKey = platform_gemini_key();
    $apiKey = $platformKey ?? mentor_gemini_key($mentor);
    if ($apiKey === null) {
        return ['ok' => false, 'code' => 'AI_ERROR', 'message' => 'The AI is temporarily unavailable. Please try again later.', 'model' => null, 'status' => 0];
    }
    $mentorModel = trim((string) ($mentor['gemini_model'] ?? ''));
    $primary = $platformKey === null && $mentorModel !== '' ? $mentorModel : GEMINI_MODEL;
    // Existing deployments use the moving Flash-Lite alias. Pin that alias to a supported model.
    $models = array_values(array_unique(array_map(
        static fn (string $model): string => $model === 'gemini-flash-lite-latest' ? 'gemini-3.5-flash-lite' : $model,
        [$primary, GEMINI_FALLBACK_MODEL]
    )));

    $gen = ['maxOutputTokens' => (int) ($opts['max_tokens'] ?? 1024)];
    if (!empty($opts['json'])) {
        $gen = array_merge(['responseMimeType' => 'application/json'], $gen);
    }
    $payload = [
        'contents' => [['role' => 'user', 'parts' => $opts['parts']]],
        'generationConfig' => $gen,
    ];
    if (!empty($opts['system'])) {
        $payload['systemInstruction'] = ['parts' => [['text' => (string) $opts['system']]]];
    }

    $last = ['ok' => false, 'code' => 'AI_ERROR', 'message' => 'The AI did not answer. Please try again.', 'model' => $primary, 'status' => 0];
    $started = time();
    foreach ($models as $i => $model) {
        // The app waits ~90s in total, so the fallback only gets what is left of an 80s budget.
        $elapsed = time() - $started;
        if ($i > 0 && $elapsed > 65) {
            break;
        }
        $timeout = max(10, min((int) GEMINI_TIMEOUT, 80 - $elapsed));
        $payload['generationConfig'] = $gen;
        if (!preg_match('/^gemini-[34][.-]/', $model)) {
            $payload['generationConfig']['temperature'] = (float) ($opts['temperature'] ?? 0.4);
            $payload['generationConfig']['thinkingConfig'] = ['thinkingBudget' => 0];
        }
        [$status, $json, , $curlErr] = gemini_http($model, $apiKey, $payload, $timeout);
        $curlErr = str_replace($apiKey, '[redacted]', $curlErr);

        if ($status === 0) {
            $last = ['ok' => false, 'code' => 'AI_UNREACHABLE', 'message' => 'The AI service could not be reached. Please try again.', 'model' => $model, 'status' => 0, 'detail' => $curlErr];
            continue; // try fallback
        }

        if ($status === 200 && $json) {
            $cand = $json['candidates'][0] ?? null;
            $finish = (string) ($cand['finishReason'] ?? '');
            $text = '';
            foreach (($cand['content']['parts'] ?? []) as $p) {
                if (isset($p['text']) && empty($p['thought'])) {
                    $text .= $p['text'];
                }
            }
            $usage = $json['usageMetadata'] ?? [];
            $u = [
                isset($usage['promptTokenCount']) ? (int) $usage['promptTokenCount'] : null,
                isset($usage['candidatesTokenCount']) ? (int) $usage['candidatesTokenCount'] : null,
                isset($usage['totalTokenCount']) ? (int) $usage['totalTokenCount'] : null,
            ];
            if ($finish === 'MAX_TOKENS') {
                return ['ok' => false, 'code' => 'AI_TRUNCATED', 'message' => 'The AI answer was cut off. Please try again.', 'model' => $model, 'status' => 200, 'usage' => $u];
            }
            if (trim($text) === '') {
                $block = $json['promptFeedback']['blockReason'] ?? $finish;
                return ['ok' => false, 'code' => 'AI_ERROR', 'message' => 'The AI returned no answer' . ($block ? " ($block)" : '') . '. Try a different image.', 'model' => $model, 'status' => 200, 'usage' => $u];
            }
            return ['ok' => true, 'text' => $text, 'model' => $model, 'finish' => $finish, 'usage' => $u];
        }

        $errStatus = (string) ($json['error']['status'] ?? '');
        $errMsg = str_replace($apiKey, '[redacted]', (string) ($json['error']['message'] ?? ''));
        $reasons = '';
        foreach (($json['error']['details'] ?? []) as $d) {
            if (isset($d['reason'])) {
                $reasons .= ' ' . $d['reason'];
            }
        }

        if ($status === 429 || $errStatus === 'RESOURCE_EXHAUSTED') {
            return ['ok' => false, 'code' => 'MENTOR_KEY_LIMIT', 'message' => 'The scanner is busy right now. Please try again in a few minutes.', 'model' => $model, 'status' => $status];
        }
        if ($status === 401 || $status === 403 || ($status === 400 && (strpos($reasons, 'API_KEY_INVALID') !== false || stripos($errMsg, 'API key') !== false))) {
            if ($platformKey !== null) {
                return ['ok' => false, 'code' => 'AI_ERROR', 'message' => 'The AI is temporarily unavailable. Please try again later.', 'model' => $model, 'status' => $status];
            }
            return ['ok' => false, 'code' => 'MENTOR_KEY_INVALID', 'message' => "The AI isn't set up correctly. Please contact your mentor.", 'model' => $model, 'status' => $status];
        }
        if (($status === 404 || $status === 503 || $status === 500 || $status === 504) && $i < count($models) - 1) {
            $last = ['ok' => false, 'code' => 'AI_ERROR', 'message' => 'The AI is temporarily unavailable.', 'model' => $model, 'status' => $status];
            continue; // fallback model
        }
        return ['ok' => false, 'code' => 'AI_ERROR', 'message' => $status === 400 ? 'The AI could not read that request. Try a different chart image.' : 'The AI is temporarily unavailable. Please try again shortly.', 'model' => $model, 'status' => $status, 'detail' => substr($errMsg, 0, 300)];
    }
    return $last;
}

/** Parses a JSON object out of model text (tolerates ```json fences / leading prose). */
function parse_model_json(string $text): ?array
{
    $t = trim($text);
    $t = preg_replace('/^```(?:json)?\s*/i', '', $t);
    $t = preg_replace('/\s*```$/', '', $t);
    $d = json_decode($t, true);
    if (is_array($d) && !array_is_list_compat($d)) {
        return $d;
    }
    $a = strpos($t, '{');
    $b = strrpos($t, '}');
    if ($a !== false && $b !== false && $b > $a) {
        $d = json_decode(substr($t, $a, $b - $a + 1), true);
        if (is_array($d) && !array_is_list_compat($d)) {
            return $d;
        }
    }
    return null;
}

function array_is_list_compat(array $a): bool
{
    return $a === [] || array_keys($a) === range(0, count($a) - 1);
}

/** Maps a gemini_generate error to the API's HTTP status. */
function gemini_error_status(string $code): int
{
    switch ($code) {
        case 'MENTOR_KEY_LIMIT':
            return 429;
        case 'MENTOR_KEY_INVALID':
        case 'AI_ERROR':
        case 'AI_TRUNCATED':
            return 502;
        case 'AI_UNREACHABLE':
            return 504;
    }
    return 502;
}
