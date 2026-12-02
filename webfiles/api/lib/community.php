<?php
/** Legacy community (Volley). Errors are HTTP 200 + success:false because Volley drops error bodies. */

function community_fail(string $message): void
{
    json_out(['success' => false, 'message' => $message, 'error' => $message], 200);
}

function community_profile(int $userId): ?array
{
    return $userId > 0 ? db_one('SELECT * FROM community_profiles WHERE user_id = ?', [$userId]) : null;
}

/** The mentor a community user belongs to: the X-Mentor-Code header, else their most recent student row. */
function community_user_mentor(int $userId): ?int
{
    $scope = legacy_mentor_scope();
    if ($scope !== null) {
        return $scope;
    }
    $mid = db_val('SELECT mentor_id FROM students WHERE user_id = ? ORDER BY last_seen DESC LIMIT 1', [$userId]);
    return $mid !== null ? (int) $mid : null;
}

function community_post_json(array $r, int $viewerId): array
{
    return [
        'post_uuid' => $r['post_uuid'],
        'user_id' => (int) $r['user_id'],
        'username' => (string) $r['username'],
        'display_name' => (string) ($r['display_name'] ?: $r['username']),
        'avatar_url' => upload_url($r['avatar_path']),
        'verified' => (int) $r['verified'],
        'content' => (string) $r['content'],
        'media_url' => upload_url($r['media_path']),
        'has_media' => (int) $r['has_media'],
        'like_count' => (int) $r['like_count'],
        'comment_count' => (int) $r['comment_count'],
        'created_at' => $r['created_at'],
        'is_liked_by_me' => (int) ($r['liked'] ?? 0) > 0 ? 1 : 0,
    ];
}
