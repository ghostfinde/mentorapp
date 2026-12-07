<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $id = post_int('id');
    if ($action === 'save') {
        $name = post_str('name', 80);
        $url = post_str('url', 500);
        $removeLogo = post_bool('remove_logo');
        $logo = $removeLogo ? '' : post_str('logo_url', 500);
        if ($name === '' || !is_valid_url($url)) {
            flash('error', 'Enter a broker name and a full https:// link.');
            redirect('brokers.php' . ($id ? '?edit=' . $id : '?add=1'));
        }
        if ($logo !== '' && !is_valid_url($logo)) {
            $logo = '';
        }
        $old = $id > 0 ? db_one('SELECT logo_url FROM broker_links WHERE id = ? AND mentor_id = ?', [$id, $mid]) : null;
        if ($logo === '' && $old && $old['logo_url'] && !preg_match('~^https?://~i', $old['logo_url']) && !$removeLogo) {
            $logo = $old['logo_url']; // keep the uploaded logo
        }
        try {
            $up = save_image_upload('logo_file', 'logos');
            if ($up) {
                if ($old) {
                    delete_upload($old['logo_url']);
                }
                $logo = $up;
            }
        } catch (RuntimeException $e) {
            flash('error', $e->getMessage());
        }
        $note = post_str('note', 160);
        $vals = [$name, $url, $logo !== '' ? $logo : null, $note !== '' ? $note : null, post_int('sort_order')];
        if ($id > 0) {
            db_exec('UPDATE broker_links SET name = ?, url = ?, logo_url = ?, note = ?, sort_order = ? WHERE id = ? AND mentor_id = ?', array_merge($vals, [$id, $mid]));
        } else {
            db_exec('INSERT INTO broker_links (name, url, logo_url, note, sort_order, mentor_id) VALUES (?, ?, ?, ?, ?, ?)', array_merge($vals, [$mid]));
        }
        mentor_touch($mid);
        flash('success', 'Broker link saved.');
    } elseif ($action === 'delete') {
        db_exec('DELETE FROM broker_links WHERE id = ? AND mentor_id = ?', [$id, $mid]);
        mentor_touch($mid);
        flash('success', 'Broker link deleted.');
    }
    redirect('brokers.php');
}

$rows = db_all('SELECT * FROM broker_links WHERE mentor_id = ? ORDER BY sort_order, id', [$mid]);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM broker_links WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$e = $edit ?: ['id' => 0, 'name' => '', 'url' => '', 'logo_url' => '', 'note' => '', 'sort_order' => count($rows) + 1];
$adding = !$edit && isset($_GET['add']);
$title = $adding ? 'Add a broker link' : ($edit ? 'Edit broker link' : 'Broker links');
admin_header($title, ['assets/brokers.css']);
?>
<div class="broker-workspace">
<?php if ($edit || $adding): ?>
  <form method="post" id="broker-form" class="broker-card broker-editor" enctype="multipart/form-data">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save">
    <input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <div class="broker-fields">
      <label class="broker-main-field">Broker name
        <input type="text" name="name" maxlength="80" required value="<?= h($e['name']) ?>">
      </label>
      <label class="broker-main-field">Broker URL
        <input type="url" name="url" maxlength="500" required value="<?= h($e['url']) ?>" placeholder="https://">
      </label>
      <label>Note <span class="muted small">(optional)</span>
        <input type="text" name="note" maxlength="160" value="<?= h($e['note']) ?>" placeholder="Recommended">
      </label>
      <label>Display order
        <input class="broker-order-field" type="number" name="sort_order" value="<?= (int) $e['sort_order'] ?>" aria-describedby="broker-order-help">
      </label>
      <p id="broker-order-help" class="broker-help">Lower numbers appear first.</p>
    </div>

    <details class="broker-logo">
      <summary>Logo <span class="muted small">(optional)</span></summary>
      <div class="broker-fields broker-logo-fields">
        <?php if ($e['logo_url']): ?>
          <div class="broker-current-logo">
            <img class="mini" src="<?= h(upload_url($e['logo_url'])) ?>" alt="Current broker logo">
            <label><input type="checkbox" name="remove_logo" value="1"> Remove logo</label>
          </div>
        <?php endif; ?>
        <label>Logo URL
          <input type="url" name="logo_url" maxlength="500" value="<?= h(preg_match('~^https?://~i', (string) $e['logo_url']) ? $e['logo_url'] : '') ?>" placeholder="https://">
        </label>
        <label>Or upload an image
          <input type="file" name="logo_file" accept="image/png,image/jpeg,image/webp">
        </label>
      </div>
    </details>

    <div class="broker-actions">
      <a class="btn" href="brokers.php">Cancel</a>
      <button class="btn btn-primary" type="submit">Save link</button>
    </div>
  </form>
  <?php if ($edit): ?>
    <form method="post" class="broker-delete">
      <?= csrf_field() ?>
      <input type="hidden" name="action" value="delete">
      <input type="hidden" name="id" value="<?= (int) $edit['id'] ?>">
      <button class="btn btn-danger" type="submit" data-confirm="Delete this broker link?">Delete link</button>
    </form>
  <?php endif; ?>
  <script>
    document.getElementById('broker-form').addEventListener('invalid', event => {
      const logo = event.target.closest('details');
      if (logo) logo.open = true;
    }, true);
  </script>
<?php else: ?>
  <div class="broker-toolbar">
    <p>Share recommended and affiliate broker links in your students’ app.</p>
    <a class="btn" href="?add=1">Add link</a>
  </div>
  <?php if ($rows): ?>
    <ul class="broker-card broker-list" role="list" aria-label="Broker links">
      <?php foreach ($rows as $r): ?>
        <li class="broker-row">
          <span class="broker-order" aria-label="Display order <?= (int) $r['sort_order'] ?>" title="Display order"><?= (int) $r['sort_order'] ?></span>
          <div class="broker-info">
            <strong><?= h($r['name']) ?></strong>
            <a href="<?= h($r['url']) ?>" target="_blank" rel="noopener" title="<?= h($r['url']) ?>"><?= h(parse_url($r['url'], PHP_URL_HOST) ?: $r['url']) ?></a>
            <?php if (!empty($r['note'])): ?><span><?= h($r['note']) ?></span><?php endif; ?>
          </div>
          <a class="btn broker-edit" href="?edit=<?= (int) $r['id'] ?>" aria-label="Edit <?= h($r['name']) ?>">Edit</a>
        </li>
      <?php endforeach; ?>
    </ul>
  <?php else: ?>
    <p class="broker-card broker-empty">No broker links yet.</p>
  <?php endif; ?>
<?php endif; ?>
</div>
<?php
admin_footer();
