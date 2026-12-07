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
            redirect('strategies.php');
        }
        redirect('strategies.php?add=1');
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
$adding = !$edit && isset($_GET['add']);
$title = $adding ? 'Add a custom strategy' : ($edit ? 'Edit strategy' : 'Scanner strategies');
admin_header($title, ['assets/strategies.css']);
?>
<div class="strategy-workspace">
<?php if ($edit || $adding):
    $builtin = $edit && $edit['is_builtin'] ? db_one('SELECT * FROM strategies WHERE skey = ?', [$edit['key']]) : null;
    $raw = $edit ? ms_row($mid, $edit['id']) : [];
    $prompt = $adding ? (string) db_val("SELECT prompt FROM strategies WHERE skey = 'price_action'") : $raw['prompt_override'];
?>
  <div class="strategy-editor">
    <form method="post" class="strategy-card">
      <?= csrf_field() ?>
      <input type="hidden" name="action" value="<?= $adding ? 'add' : 'save' ?>">
      <?php if ($edit): ?><input type="hidden" name="id" value="<?= (int) $edit['id'] ?>"><?php endif; ?>
      <div class="strategy-editor-body">
        <?php if ($edit): ?>
          <div class="strategy-editor-heading">
            <h2><?= h(trim($edit['emoji'] . ' ' . $edit['name'])) ?></h2>
            <p class="muted small"><code><?= h($edit['key']) ?></code><?= $builtin ? ' · Leave a field empty to use the built-in default.' : '' ?></p>
            <?php if ($edit['tagline'] !== ''): ?><p class="muted small"><?= h($edit['tagline']) ?></p><?php endif; ?>
          </div>
        <?php endif; ?>
        <div class="strategy-editor-fields">
          <label>Name
            <input type="text" name="name" maxlength="80" value="<?= h($raw['name'] ?? '') ?>" placeholder="<?= h($builtin['name'] ?? '') ?>"<?= $builtin ? '' : ' required' ?>>
          </label>
          <label>Emoji
            <input type="text" name="emoji" maxlength="16" value="<?= h($raw['emoji'] ?? '') ?>" placeholder="<?= h($builtin['emoji'] ?? '📈') ?>">
          </label>
          <label>Tagline
            <input type="text" name="tagline" maxlength="160" value="<?= h($raw['tagline'] ?? '') ?>" placeholder="<?= h($builtin['tagline'] ?? '') ?>">
          </label>
          <?php if ($adding): ?>
            <label class="strategy-span">Key <span class="muted small">(letters, numbers, underscores)</span>
              <input type="text" name="skey" maxlength="40" required placeholder="my_gold_setup">
            </label>
          <?php endif; ?>
          <label class="strategy-span"><?= $builtin ? 'Prompt override' : 'System prompt' ?>
            <textarea name="prompt" rows="8" class="mono"<?= $builtin ? '' : ' required' ?><?= $adding ? ' aria-describedby="strategy-example-help"' : '' ?>><?= h($prompt) ?></textarea>
          </label>
        </div>
        <?php if ($adding): ?>
          <p class="strategy-editor-help" id="strategy-example-help">Start with the example and adapt the Method section.</p>
        <?php endif; ?>
        <details class="strategy-editor-help">
          <summary>Required scanner response fields</summary>
          <p>Keep these JSON fields in the prompt so the app can display the result. <code>trend, confidence, patterns, support, resistance, bias, timeframe, entry, stop_loss, take_profit, rr_ratio, strategy</code></p>
        </details>
      </div>
      <div class="strategy-actions">
        <a class="btn" href="strategies.php">Cancel</a>
        <button class="btn btn-primary" type="submit"><?= $adding ? 'Add strategy' : 'Save strategy' ?></button>
      </div>
    </form>
    <?php if ($builtin): ?>
      <details class="strategy-card strategy-default">
        <summary>View built-in prompt</summary>
        <pre class="prompt"><?= h($builtin['prompt']) ?></pre>
      </details>
    <?php endif; ?>
    <?php if ($edit): ?>
      <form method="post" class="strategy-secondary">
        <?= csrf_field() ?>
        <input type="hidden" name="action" value="<?= $builtin ? 'reset' : 'delete' ?>">
        <input type="hidden" name="id" value="<?= (int) $edit['id'] ?>">
        <?php if ($builtin): ?>
          <button class="btn" type="submit" data-confirm="Reset this strategy to the built-in default?">Reset to default</button>
        <?php else: ?>
          <button class="btn btn-danger" type="submit" data-confirm="Delete this custom strategy?">Delete strategy</button>
        <?php endif; ?>
      </form>
    <?php endif; ?>
  </div>
<?php else: ?>
  <div class="strategy-toolbar">
    <p id="strategy-list-help">Choose what students see. Lower numbers come first.</p>
    <a class="btn" href="?add=1">Add strategy</a>
  </div>
  <form method="post" class="strategy-card" aria-label="Scanner strategy order and visibility" aria-describedby="strategy-list-help">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="order">
    <div class="strategy-columns strategy-list-heading" aria-hidden="true"><span>Strategy</span><span>On</span><span>Order</span></div>
    <ul class="strategy-list" role="list">
      <?php foreach ($all as $s): $id = (int) $s['id']; ?>
        <li class="strategy-columns strategy-item">
          <div class="strategy-description">
            <span class="strategy-icon" aria-hidden="true"><?= h($s['emoji']) ?></span>
            <div>
              <span class="strategy-name"><?= h($s['name']) ?></span>
              <span class="strategy-meta">
                <span><?= $s['is_builtin'] ? ($s['overridden'] ? 'Built-in · Custom prompt' : 'Built-in') : 'Custom' ?></span>
                <?php if ($s['tagline'] !== ''): ?><span class="strategy-tagline"><?= h($s['tagline']) ?></span><?php endif; ?>
              </span>
            </div>
          </div>
          <label class="strategy-enabled">
            <input type="checkbox" name="enabled[<?= $id ?>]" value="1" aria-label="Show <?= h($s['name']) ?> in the app"<?= $s['enabled'] ? ' checked' : '' ?>>
          </label>
          <input type="number" name="sort[<?= $id ?>]" value="<?= (int) $s['sort_order'] ?>" aria-label="Order for <?= h($s['name']) ?>">
          <a class="btn" href="?edit=<?= $id ?>" aria-label="Edit <?= h($s['name']) ?>">Edit</a>
        </li>
      <?php endforeach; ?>
    </ul>
    <div class="strategy-actions">
      <button class="btn btn-primary" type="submit">Save order &amp; switches</button>
    </div>
  </form>
<?php endif; ?>
</div>
<?php
admin_footer();
