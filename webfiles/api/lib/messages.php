<?php
/** Mentor → student inbox. Read/delete state lives in message_states per viewer. */

/** Messages visible to this student (broadcasts + messages for the licence's product), newest first. */
function inbox_messages(array $mentor, ?array $student, ?array $license, ?int $onlyId = null, int $limit = 100): array
{
    $sKey = $student ? 's' . (int) $student['id'] : '';
    $lKey = $license ? 'l' . (int) $license['id'] : '';
    $sql = 'SELECT m.*, ss.is_read AS s_read, ss.deleted AS s_deleted, ls.deleted AS l_deleted
            FROM messages m
            LEFT JOIN message_states ss ON ss.message_id = m.id AND ss.viewer_key = ?
            LEFT JOIN message_states ls ON ls.message_id = m.id AND ls.viewer_key = ?
            WHERE m.mentor_id = ? AND (m.product_id IS NULL' . ($license ? ' OR m.product_id = ?' : '') . ')';
    $params = [$sKey, $lKey, $mentor['id']];
    if ($license) {
        $params[] = $license['product_id'];
    }
    if ($onlyId !== null) {
        $sql .= ' AND m.id = ?';
        $params[] = $onlyId;
    }
    $sql .= ' AND COALESCE(ss.deleted, 0) = 0 AND COALESCE(ls.deleted, 0) = 0 ORDER BY m.id DESC LIMIT ' . (int) $limit;
    return db_all($sql, $params);
}

function inbox_format(array $r, array $mentor, ?array $license): array
{
    return [
        'id' => (int) $r['id'],
        'license_key' => $license ? $license['license_key'] : '',
        'mentor_name' => $mentor['app_name'],
        'subject' => $r['subject'],
        'message' => $r['body'],
        'created_at' => $r['created_at'],
        'timestamp' => epoch_ms($r['created_at']),
        'is_read' => (int) ($r['s_read'] ?? 0) === 1,
        'priority' => $r['priority'],
        'attachment_url' => $r['attachment_url'] ? upload_url($r['attachment_url']) : '',
    ];
}

function inbox_set_state(int $messageId, string $viewerKey, ?bool $read, ?bool $deleted): void
{
    $isRead = $read === null ? 0 : ($read ? 1 : 0);
    $isDel = $deleted === null ? 0 : ($deleted ? 1 : 0);
    $updates = [];
    if ($read !== null) {
        $updates[] = 'is_read = VALUES(is_read)';
    }
    if ($deleted !== null) {
        $updates[] = 'deleted = VALUES(deleted)';
    }
    $updates[] = 'updated_at = VALUES(updated_at)';
    db_exec(
        'INSERT INTO message_states (message_id, viewer_key, is_read, deleted, updated_at) VALUES (?, ?, ?, ?, ?)
         ON DUPLICATE KEY UPDATE ' . implode(', ', $updates),
        [$messageId, $viewerKey, $isRead, $isDel, now()]
    );
}
