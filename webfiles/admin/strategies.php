<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
mentor_sync_builtin_strategies($mid);

function ms_row(int $mid, int $id): ?array
{
    return db_one('SELECT * FROM mentor_strategies WHERE id = ? AND mentor_id = ?', [$id, $mid]);
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);

    if ($action === 'order') {
        $orders = $_POST['sort'] ?? [];
        $enabled = $_POST['enabled'] ?? [];
        if (is_array($orders)) {
            foreach ($orders as $id => $o) {
                db_exec('UPDATE mentor_strategies SET sort_order = ?, enabled = ?, updated_at = ? WHERE id = ? AND mentor_id = ?',
                    [(int) $o, isset($enabled[$id]) ? 1 : 0, now(), (int) $id, $mid]);
            }
        }
        if (!db_val('SELECT 1 FROM mentor_strategies WHERE mentor_id = ? AND enabled = 1 LIMIT 1', [$mid])) {
            db_exec("UPDATE mentor_strategies SET enabled = 1 WHERE mentor_id = ? AND skey = 'price_action'", [$mid]);
            flash('info', 'At least one strategy must stay on, so Price Action was re-enabled.');
        }
        mentor_touch($mid);
        flash('success', 'Strategies updated.');
        redirect('strategies.php');
    }

    if ($action === 'save') {
        $id = post_int('id');
        $row = ms_row($mid, $id);
        if (!$row) {
            redirect('strategies.php');
        }
        $name = post_str('name', 80);
        $emoji = post_str('emoji', 16);
        $tagline = post_str('tagline', 160);
        $prompt = trim((string) post('prompt', ''));
        if ((int) $row['is_builtin'] === 0 && ($name === '' || $prompt === '')) {
            flash('error', 'Custom strategies need a name and a prompt.');
            redirect('strategies.php?edit=' . $id);
        }
        db_exec('UPDATE mentor_strategies SET name = ?, emoji = ?, tagline = ?, prompt_override = ?, updated_at = ? WHERE id = ? AND mentor_id = ?',
            [$name !== '' ? $name : null, $emoji !== '' ? $emoji : null, $tagline !== '' ? $tagline : null, $prompt !== '' ? substr($prompt, 0, 20000) : null, now(), $id, $mid]);
        mentor_touch($mid);
        flash('success', 'Strategy saved.');
        redirect('strategies.php');
    }

    if ($action === 'reset') {
        db_exec('UPDATE mentor_strategies SET name = NULL, emoji = NULL, tagline = NULL, prompt_override = NULL, updated_at = ? WHERE id = ? AND mentor_id = ? AND is_builtin = 1',
            [now(), post_int('id'), $mid]);
        mentor_touch($mid);
        flash('success', 'Strategy reset to the built-in default.');
        redirect('strategies.php');
    }

    if ($action === 'add') {
        $key = strtolower(preg_replace('/[^a-z0-9_]/i', '_', post_str('skey', 40)));
        $key = trim(preg_replace('/_+/', '_', $key), '_');
        $name = post_str('name', 80);
        $prompt = trim((string) post('prompt', ''));
        if ($key === '' || $name === '' || $prompt === '') {
            flash('error', 'Key, name and prompt are required.');
        } elseif (db_val('SELECT 1 FROM strategies WHERE skey = ?', [$key]) || db_val('SELECT 1 FROM mentor_strategies WHERE mentor_id = ? AND skey = ?', [$mid, $key])) {
            flash('error', 'That key is already used. Pick another one.');
        } else {
            $max = (int) db_val('SELECT COALESCE(MAX(sort_order),0) FROM mentor_strategies WHERE mentor_id = ?', [$mid]);
            db_exec('INSERT INTO mentor_strategies (mentor_id, skey, is_builtin, enabled, sort_order, name, emoji, tagline, prompt_override, updated_at) VALUES (?, ?, 0, 1, ?, ?, ?, ?, ?, ?)',
                [$mid, $key, $max + 1, $name, post_str('emoji', 16) ?: '📈', post_str('tagline', 160), substr($prompt, 0, 20000), now()]);
            mentor_touch($mid);
            flash('success', 'Custom strategy added.');
        }
        redirect('strategies.php');
    }

    if ($action === 'delete') {
        db_exec('DELETE FROM mentor_strategies WHERE id = ? AND mentor_id = ? AND is_builtin = 0', [post_int('id'), $mid]);
        mentor_touch($mid);
        flash('success', 'Custom strategy deleted.');
        redirect('strategies.php');
    }
}

$all = mentor_strategies($mid, false);
$editId = (int) ($_GET['edit'] ?? 0);
$edit = null;
foreach ($all as $s) {
    if ($s['id'] === $editId) {
        $edit = $s;
    }
}
$examplePrompt = (string) db_val("SELECT prompt FROM strategies WHERE skey = 'price_action'");

admin_header('Scanner strategies');

if ($edit):
    $builtin = $edit['is_builtin'] ? db_one('SELECT * FROM strategies WHERE skey = ?', [$edit['key']]) : null;
    $raw = ms_row($mid, $edit['id']);
?>
<form method="post" class="card">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save">
  <input type="hidden" name="id" value="<?= (int) $edit['id'] ?>">
  <h2><?= h($edit['emoji'] . ' ' . $edit['name']) ?> <span class="muted small">(<?= h($edit['key']) ?>)</span></h2>
  <?php if ($builtin): ?><p class="muted small">Leave a field empty to use the built-in default.</p><?php endif; ?>
  <div class="row3">
    <label>Name <input type="text" name="name" maxlength="80" value="<?= h($raw['name']) ?>" placeholder="<?= h($builtin['name'] ?? '') ?>"></label>
    <label>Emoji <input type="text" name="emoji" maxlength="16" value="<?= h($raw['emoji']) ?>" placeholder="<?= h($builtin['emoji'] ?? '') ?>"></label>
    <label>Tagline <input type="text" name="tagline" maxlength="160" value="<?= h($raw['tagline']) ?>" placeholder="<?= h($builtin['tagline'] ?? '') ?>"></label>
  </div>
  <label><?= $builtin ? 'Prompt override (empty = built-in prompt)' : 'System prompt' ?>
    <textarea name="prompt" rows="18" class="mono"><?= h($raw['prompt_override']) ?></textarea>
  </label>
  <p class="muted small">The prompt must make the AI answer with the scanner JSON (trend, confidence, patterns, support, resistance, bias, timeframe, entry, stop_loss, take_profit, rr_ratio, strategy) or the app cannot show the result.</p>
  <button class="btn btn-primary" type="submit">Save</button>
  <a class="btn" href="strategies.php">Cancel</a>
</form>
<?php if ($builtin): ?>
  <div class="card">
    <h3>Built-in prompt</h3>
    <pre class="prompt"><?= h($builtin['prompt']) ?></pre>
    <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="reset"><input type="hidden" name="id" value="<?= (int) $edit['id'] ?>">
      <button class="btn btn-danger" type="submit" data-confirm="Reset this strategy to the built-in default?">Reset to default</button></form>
  </div>
<?php endif; ?>
<?php else: ?>
<form method="post" class="card">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="order">
  <p class="muted small">Tick the strategies your students can pick. Lower numbers show first.</p>
  <div class="table-wrap"><table>
    <thead><tr><th>On</th><th>Order</th><th>Strategy</th><th>Key</th><th>Type</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($all as $s): ?>
      <tr>
        <td><input type="checkbox" name="enabled[<?= (int) $s['id'] ?>]" value="1"<?= $s['enabled'] ? ' checked' : '' ?>></td>
        <td><input type="number" class="w-sm" name="sort[<?= (int) $s['id'] ?>]" value="<?= (int) $s['sort_order'] ?>"></td>
        <td><?= h($s['emoji'] . ' ' . $s['name']) ?><div class="muted small"><?= h($s['tagline']) ?></div></td>
        <td><code><?= h($s['key']) ?></code></td>
        <td><?= $s['is_builtin'] ? ($s['overridden'] ? 'Built-in (custom prompt)' : 'Built-in') : 'Custom' ?></td>
        <td class="nowrap"><a class="btn btn-sm" href="?edit=<?= (int) $s['id'] ?>">Edit</a>
          <?php if (!$s['is_builtin']): ?>
            <button class="btn btn-sm btn-danger" type="submit" form="del<?= (int) $s['id'] ?>" data-confirm="Delete this custom strategy?">Delete</button>
          <?php endif; ?></td>
      </tr>
    <?php endforeach; ?>
    </tbody>
  </table></div>
  <button class="btn btn-primary" type="submit">Save order &amp; switches</button>
</form>
<?php foreach ($all as $s): if (!$s['is_builtin']): ?>
  <form id="del<?= (int) $s['id'] ?>" method="post" class="hidden"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $s['id'] ?>"></form>
<?php endif; endforeach; ?>

<form method="post" class="card">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="add">
  <h2>Add a custom strategy</h2>
  <div class="row3">
    <label>Key (letters, numbers, _) <input type="text" name="skey" maxlength="40" required placeholder="my_gold_setup"></label>
    <label>Name <input type="text" name="name" maxlength="80" required placeholder="My Gold Setup"></label>
    <label>Emoji <input type="text" name="emoji" maxlength="16" placeholder="📈"></label>
  </div>
  <label>Tagline <input type="text" name="tagline" maxlength="160"></label>
  <label>System prompt (start from the example and change the Method section)
    <textarea name="prompt" rows="14" class="mono" required><?= h($examplePrompt) ?></textarea>
  </label>
  <button class="btn btn-primary" type="submit">Add strategy</button>
</form>
<?php endif;
admin_footer();
