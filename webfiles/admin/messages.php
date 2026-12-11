<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$products = db_all('SELECT id, name FROM products WHERE mentor_id = ? ORDER BY name', [$mid]);

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'send') {
        $subject = post_str('subject', 160);
        $body = trim((string) post('body', ''));
        $priority = post_str('priority', 10);
        if (!in_array($priority, ['normal', 'high', 'urgent'], true)) {
            $priority = 'normal';
        }
        $target = post_int('product_id');
        if ($target > 0 && !db_val('SELECT id FROM products WHERE id = ? AND mentor_id = ?', [$target, $mid])) {
            $target = 0;
        }
        $att = post_str('attachment_url', 500);
        if ($att !== '' && !is_valid_url($att)) {
            flash('error', 'Attachment must be a full https:// link.');
            redirect('messages.php');
        }
        if ($subject === '' || $body === '') {
            flash('error', 'Subject and message are required.');
            redirect('messages.php');
        }
        db_exec('INSERT INTO messages (mentor_id, product_id, subject, body, priority, attachment_url, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)',
            [$mid, $target > 0 ? $target : null, $subject, substr($body, 0, 20000), $priority, $att !== '' ? $att : null, now()]);
        flash('success', $target > 0 ? 'Message sent to licence holders of the selected product.' : 'Broadcast sent to all your students.');
        redirect('messages.php');
    }
    if ($action === 'delete') {
        $id = post_int('id');
        if (db_exec('DELETE FROM messages WHERE id = ? AND mentor_id = ?', [$id, $mid])) {
            db_exec('DELETE FROM message_states WHERE message_id = ?', [$id]);
        }
        flash('success', 'Message deleted for everyone.');
        redirect('messages.php');
    }
}

[$limit, $offset, $page] = pager(30);
$rows = db_all("SELECT m.*, p.name AS product_name, (SELECT COUNT(*) FROM message_states ms WHERE ms.message_id = m.id AND ms.is_read = 1 AND ms.viewer_key LIKE 's%') AS read_count
                FROM messages m LEFT JOIN products p ON p.id = m.product_id WHERE m.mentor_id = ? ORDER BY m.id DESC LIMIT " . $limit . ' OFFSET ' . $offset, [$mid]);
admin_header('Broadcasts');
?>
<p><a class="btn" href="student_chat.php">Open private student chat</a></p>
<details class="card admin-editor">
  <summary>Compose</summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="send">
    <div class="row3">
      <label>Send to
        <select name="product_id">
          <option value="0">Everyone (broadcast)</option>
          <?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>">Licence holders: <?= h($p['name']) ?></option><?php endforeach; ?>
        </select>
      </label>
      <label>Priority <select name="priority"><option value="normal">Normal</option><option value="high">High</option><option value="urgent">Urgent</option></select></label>
      <label>Attachment link (optional) <input type="url" name="attachment_url" maxlength="500" placeholder="https://"></label>
    </div>
    <label>Subject <input type="text" name="subject" maxlength="160" required></label>
    <label>Message <textarea name="body" rows="6" required></textarea></label>
    <button class="btn btn-primary" type="submit" data-confirm="Send this message now?">Send</button>
  </form>
</details>
<div class="card">
  <h2>Sent</h2>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>To</th><th>Subject</th><th>Priority</th><th>Read by</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td class="small nowrap"><?= h($r['created_at']) ?></td><td class="small"><?= $r['product_id'] ? h($r['product_name']) : 'Everyone' ?></td>
        <td><strong><?= h($r['subject']) ?></strong><div class="small muted clamp"><?= h($r['body']) ?></div></td>
        <td><span class="badge<?= $r['priority'] === 'urgent' ? ' bad' : '' ?>"><?= h($r['priority']) ?></span></td><td><?= (int) $r['read_count'] ?></td>
        <td><form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Delete this message for everyone?">Delete</button></form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="6" class="muted">No messages yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit) ?>
</div>
<?php
admin_footer();
