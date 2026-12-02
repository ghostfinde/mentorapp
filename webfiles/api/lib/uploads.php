<?php
/** Image-only uploads into uploads/<folder>/ with random file names. */

const UPLOAD_MIME_EXT = [
    'image/jpeg' => 'jpg',
    'image/png' => 'png',
    'image/webp' => 'webp',
    'image/gif' => 'gif',
];

/**
 * Saves $_FILES[$field] (if any) to uploads/$folder/. Returns the stored relative path
 * ("products/ab12.png"), null when no file was sent, or throws RuntimeException with a user message.
 */
function save_image_upload(string $field, string $folder): ?string
{
    if (!isset($_FILES[$field]) || !is_array($_FILES[$field]) || ($_FILES[$field]['error'] ?? UPLOAD_ERR_NO_FILE) === UPLOAD_ERR_NO_FILE) {
        return null;
    }
    $f = $_FILES[$field];
    if (is_array($f['error'])) {
        throw new RuntimeException('Upload one file at a time.');
    }
    if ($f['error'] !== UPLOAD_ERR_OK) {
        throw new RuntimeException($f['error'] === UPLOAD_ERR_INI_SIZE || $f['error'] === UPLOAD_ERR_FORM_SIZE ? 'That image is too large.' : 'The upload failed. Please try again.');
    }
    if ($f['size'] <= 0 || $f['size'] > UPLOAD_MAX_BYTES) {
        throw new RuntimeException('Images must be smaller than ' . round(UPLOAD_MAX_BYTES / 1048576, 1) . ' MB.');
    }
    if (!is_uploaded_file($f['tmp_name'])) {
        throw new RuntimeException('Invalid upload.');
    }
    $finfo = new finfo(FILEINFO_MIME_TYPE);
    $mime = $finfo->file($f['tmp_name']);
    if (!is_string($mime) || !array_key_exists($mime, UPLOAD_MIME_EXT)) {
        throw new RuntimeException('Only JPG, PNG, WEBP or GIF images are allowed.');
    }
    if (@getimagesize($f['tmp_name']) === false) {
        throw new RuntimeException('That file is not a valid image.');
    }
    $folder = preg_replace('/[^a-z0-9_-]/', '', strtolower($folder));
    $dir = UPLOADS_DIR . '/' . $folder;
    if (!is_dir($dir) && !mkdir($dir, 0755, true)) {
        throw new RuntimeException('Upload folder is not writable.');
    }
    $name = random_hex(12) . '.' . UPLOAD_MIME_EXT[$mime];
    if (!move_uploaded_file($f['tmp_name'], $dir . '/' . $name)) {
        throw new RuntimeException('Could not save the image.');
    }
    @chmod($dir . '/' . $name, 0644);
    return $folder . '/' . $name;
}

/** Deletes a previously stored upload (relative path only; ignores absolute URLs). */
function delete_upload(?string $path): void
{
    if (!$path || preg_match('~^https?://~i', $path)) {
        return;
    }
    $path = ltrim(preg_replace('~^uploads/~', '', $path), '/');
    if (strpos($path, '..') !== false) {
        return;
    }
    $full = UPLOADS_DIR . '/' . $path;
    if (is_file($full)) {
        @unlink($full);
    }
}
