<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/student_commerce.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$ready = student_commerce_installed();
$sid = max(0, (int) ($_GET['student'] ?? 0));
$student = $ready && $sid > 0 ? db_one(
    'SELECT s.id, u.name, u.email FROM students s JOIN users u ON u.id = s.user_id
     WHERE s.mentor_id = ? AND s.id = ?', [$mid, $sid]
) : null;
if (($_GET['poll'] ?? '') === '1') {
    header('Cache-Control: no-store');
    if (!$student) {
        json_out(['success' => false], 404);
    }
    ok(student_chat_read($mid, $sid, 'mentor'));
}
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    if (!$student) {
        redirect('student_chat.php');
    }
    $message = post_str('message', 2000);
    $request = commerce_request_id(post('request_id'));
    if ($message === '' || $request === '') {
        flash('error', 'Enter a message before sending.');
    } else {
        student_chat_send($mid, $sid, 'mentor', $message, $request);
    }
    redirect('student_chat.php?student=' . $sid);
}
$before = max(0, (int) ($_GET['before'] ?? 0));
$thread = $student ? student_chat_read($mid, $sid, 'mentor', $before) : null;
$inbox = $ready ? db_all(
    "SELECT s.id, u.name, u.email, c.unread FROM students s JOIN users u ON u.id = s.user_id
     JOIN (SELECT student_id, MAX(id) AS last_id,
        COUNT(CASE WHEN sender = 'student' AND read_at IS NULL THEN 1 END) AS unread
        FROM student_chat_messages WHERE mentor_id = ? GROUP BY student_id) c ON c.student_id = s.id
     WHERE s.mentor_id = ? ORDER BY c.last_id DESC LIMIT 50", [$mid, $mid]
) : [];
admin_header('Student chat', ['assets/student-commerce.css']);
?>
<div class="commerce-links"><a href="messages.php">&larr; Broadcasts</a><a href="students.php">Find a student</a><a href="settings.php#support">Quick reply links</a></div>
<?php if (!$ready): ?>
  <p class="alert alert-info">Apply database upgrade 006 to enable private student chat.</p>
<?php else: ?>
<div class="student-chat-layout">
  <nav class="card student-chat-list" aria-label="Conversations">
    <h2>Conversations</h2>
    <?php foreach ($inbox as $entry): ?>
      <a class="student-chat-entry" href="?student=<?= (int) $entry['id'] ?>"<?= (int) $entry['id'] === $sid ? ' aria-current="page"' : '' ?>>
        <span><strong><?= h($entry['name']) ?></strong><small><?= h($entry['email']) ?></small></span>
        <?php if ((int) $entry['unread'] > 0): ?><span class="badge ok"><?= (int) $entry['unread'] ?> new</span><?php endif; ?>
      </a>
    <?php endforeach; ?>
    <?php if (!$inbox): ?><p class="muted small">Your conversations will appear here.</p><?php endif; ?>
  </nav>
  <section class="card">
  <?php if (!$student): ?>
    <p class="muted"><?= $sid > 0 ? 'This student is not available for private chat.' : 'Open a conversation or find a student to start one.' ?></p>
  <?php else: ?>
    <div class="commerce-title"><h2><?= h($student['name']) ?></h2><a href="students.php?id=<?= $sid ?>">Student profile</a></div>
    <?php if ($before): ?><a class="btn btn-sm" href="?student=<?= $sid ?>">Back to latest</a><?php endif; ?>
    <?php if ($thread['has_older']): ?>
      <a class="btn btn-sm" href="?student=<?= $sid ?>&amp;before=<?= (int) $thread['messages'][0]['id'] ?>" data-chat-older>Older messages</a>
    <?php endif; ?>
    <div class="student-chat-feed" role="log" aria-label="Chat messages" tabindex="0"<?= !$before ? ' data-chat-feed="1"' : '' ?>>
      <?php foreach ($thread['messages'] as $message): ?>
        <div data-chat-id="<?= (int) $message['id'] ?>" class="student-chat-message<?= $message['sender'] === 'mentor' ? ' is-mentor' : '' ?>"><?= h($message['body']) ?>
          <?php if (!empty($message['purchase_id'])): ?>
            <a class="student-chat-proof" href="pack_orders.php?id=<?= (int) $message['purchase_id'] ?>">Review proof · <?= h($message['purchase_reference']) ?></a>
          <?php endif; ?>
          <time><?= h($message['created_at']) ?></time>
        </div>
      <?php endforeach; ?>
      <?php if (!$thread['messages']): ?><p class="muted" data-chat-empty>Send the first message.</p><?php endif; ?>
    </div>
    <?php if (!$before): ?>
    <form method="post" class="student-chat-composer">
      <?= csrf_field() ?>
      <?php
      $hex = random_hex(16);
      $request = substr($hex, 0, 8) . '-' . substr($hex, 8, 4) . '-' . substr($hex, 12, 4) . '-' .
          substr($hex, 16, 4) . '-' . substr($hex, 20);
      ?>
      <input type="hidden" name="request_id" value="<?= h($request) ?>">
      <label>Message<textarea name="message" rows="2" maxlength="2000" required placeholder="Write a message…"></textarea></label>
      <button class="btn btn-primary" type="submit">Send</button>
    </form>
    <script src="<?= h(site_asset_url('assets/student-chat.js')) ?>"></script>
    <?php endif; ?>
  <?php endif; ?>
  </section>
</div>
<?php endif; ?>
<?php admin_footer(); ?>
