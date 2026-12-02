<?php
/**
 * POST community/create_post.php
 * JSON { post_uuid, user_id, has_media, content?, media_url? } or multipart with an image file
 * ("image", "media" or "file") → { success, message, post_uuid, media_url }
 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$uid = input_int('user_id');
$profile = community_profile($uid);
if (!$profile) {
    community_fail('Create your community profile first.');
}
$auth = auth_user();
if ($auth && (int) $auth['id'] !== $uid) {
    community_fail('Not allowed.');
}
rate_limit_or_fail('community_post', ['u' . $uid], 30, 3600, 'You are posting too fast. Please slow down.');

$uuid = clean_str(input('post_uuid', ''), 64);
if (!preg_match('/^[A-Za-z0-9-]{8,64}$/', $uuid)) {
    $uuid = sprintf('%s-%s-%s-%s-%s', random_hex(4), random_hex(2), random_hex(2), random_hex(2), random_hex(6));
}
if (db_val('SELECT id FROM community_posts WHERE post_uuid = ?', [$uuid])) {
    community_fail('This post already exists.');
}
$content = clean_str(input('content', ''), 5000);

$media = null;
try {
    foreach (['image', 'media', 'file'] as $f) {
        $media = save_image_upload($f, 'community');
        if ($media) {
            break;
        }
    }
} catch (RuntimeException $e) {
    community_fail($e->getMessage());
}
if (!$media) {
    $mu = clean_str(input('media_url', ''), 500);
    if (is_valid_url($mu)) {
        $media = $mu;
    }
}
$hasMedia = $media ? 1 : (input_int('has_media') === 1 ? 1 : 0);

db_exec(
    'INSERT INTO community_posts (post_uuid, user_id, mentor_id, content, media_path, has_media, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)',
    [$uuid, $uid, community_user_mentor($uid), $content !== '' ? $content : null, $media, $hasMedia, now()]
);
ok(['message' => 'Post created', 'post_uuid' => $uuid, 'media_url' => upload_url($media)]);
