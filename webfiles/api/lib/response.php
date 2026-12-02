<?php
/** JSON responses and request input for the API. */

class ApiError extends Exception
{
    public $errorCode;
    public $httpStatus;
    public $extra;

    public function __construct(string $code, string $message, int $status = 400, array $extra = [])
    {
        parent::__construct($message);
        $this->errorCode = $code;
        $this->httpStatus = $status;
        $this->extra = $extra;
    }
}

/** Sets JSON headers and installs handlers so every failure is still a JSON envelope. */
function api_init(): void
{
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    header('X-Content-Type-Options: nosniff');
    ini_set('display_errors', DEBUG ? '1' : '0');
    error_reporting(E_ALL);

    set_exception_handler(function (Throwable $e) {
        if ($e instanceof ApiError) {
            json_out(array_merge(['success' => false, 'error' => $e->errorCode, 'message' => $e->getMessage()], $e->extra), $e->httpStatus);
        }
        error_log('MentorApp API error: ' . $e->getMessage() . ' @ ' . $e->getFile() . ':' . $e->getLine());
        $msg = DEBUG ? $e->getMessage() : 'Something went wrong on our side. Please try again.';
        json_out(['success' => false, 'error' => 'SERVER_ERROR', 'message' => $msg], 500);
    });
}

function json_out(array $data, int $status = 200): void
{
    if (!headers_sent()) {
        http_response_code($status);
        header('Content-Type: application/json; charset=utf-8');
    }
    echo json_encode($data, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function ok(array $data = []): void
{
    json_out(array_merge(['success' => true], $data), 200);
}

/** Throws an ApiError; the exception handler renders it. */
function fail(string $code, string $message, int $status = 400, array $extra = []): void
{
    throw new ApiError($code, $message, $status, $extra);
}

function require_method(string $method): void
{
    $m = $_SERVER['REQUEST_METHOD'] ?? 'GET';
    if (strtoupper($m) !== strtoupper($method)) {
        fail('METHOD_NOT_ALLOWED', "Use $method for this endpoint.", 405);
    }
}

/** Decoded JSON body (cached). Falls back to form fields for urlencoded/multipart posts. */
function body(): array
{
    static $body = null;
    if ($body !== null) {
        return $body;
    }
    $body = [];
    $raw = file_get_contents('php://input');
    if (is_string($raw) && $raw !== '') {
        $decoded = json_decode($raw, true);
        if (is_array($decoded)) {
            $body = $decoded;
        }
    }
    if (!$body && !empty($_POST)) {
        $body = $_POST;
    }
    return $body;
}

/** A value from the JSON body, then POST form, then query string. */
function input(string $key, $default = null)
{
    $b = body();
    if (array_key_exists($key, $b)) {
        return $b[$key];
    }
    if (array_key_exists($key, $_POST)) {
        return $_POST[$key];
    }
    if (array_key_exists($key, $_GET)) {
        return $_GET[$key];
    }
    return $default;
}

function request_header(string $name): ?string
{
    $key = 'HTTP_' . strtoupper(str_replace('-', '_', $name));
    if (isset($_SERVER[$key]) && $_SERVER[$key] !== '') {
        return (string) $_SERVER[$key];
    }
    if ($name === 'Authorization') {
        foreach (['REDIRECT_HTTP_AUTHORIZATION', 'HTTP_AUTHORIZATION'] as $k) {
            if (!empty($_SERVER[$k])) {
                return (string) $_SERVER[$k];
            }
        }
        if (function_exists('apache_request_headers')) {
            foreach (apache_request_headers() as $k => $v) {
                if (strcasecmp($k, 'Authorization') === 0) {
                    return (string) $v;
                }
            }
        }
    }
    return null;
}

function input_int(string $key, int $default = 0): int
{
    $v = input($key, null);
    if ($v === null || $v === '' || !is_numeric($v)) {
        return $default;
    }
    return (int) $v;
}

function input_bool(string $key): bool
{
    $v = input($key, false);
    return $v === true || $v === 1 || $v === '1' || $v === 'true';
}
