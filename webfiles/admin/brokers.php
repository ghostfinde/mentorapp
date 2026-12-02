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
        $logo = post_str('logo_url', 500);
        if ($name === '' || !is_valid_url($url)) {
            flash('error', 'Enter a broker name and a full https:// link.');
            redirect('brokers.php' . ($id ? '?edit=' . $id : ''));
        }
        if ($logo !== '' && !is_valid_url($logo)) {
            $logo = '';
        }
        $old = $id > 0 ? db_one('SELECT logo_url FROM broker_links WHERE id = ? AND mentor_id = ?', [$id, $mid]) : null;
        if ($logo === '' && $old && $old['logo_url'] && !preg_match('~^https?://~i', $old['logo_url']) && !post_bool('remove_logo')) {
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
admin_header('Broker links');
?>
<p class="muted">Your affiliate / recommended broker links, shown in the app.</p>
<div class="card">
  <div class="table-wrap"><table>
    <thead><tr><th>Order</th><th>Name</th><th>Link</th><th>Note</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td><?= (int) $r['sort_order'] ?></td><td><?= h($r['name']) ?></td>
        <td class="small"><a href="<?= h($r['url']) ?>" target="_blank" rel="noopener"><?= h($r['url']) ?></a></td><td><?= h($r['note']) ?></td>
        <td class="nowrap"><a class="btn btn-sm" href="?edit=<?= (int) $r['id'] ?>">Edit</a>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Delete this link?">Delete</button></form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="5" class="muted">No broker links yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<form method="post" class="card" enctype="multipart/form-data">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
  <h2><?= $edit ? 'Edit link' : 'Add a broker link' ?></h2>
  <div class="row3">
    <label>Name <input type="text" name="name" maxlength="80" required value="<?= h($e['name']) ?>"></label>
    <label>Link (https://) <input type="url" name="url" maxlength="500" required value="<?= h($e['url']) ?>"></label>
    <label>Note <input type="text" name="note" maxlength="160" value="<?= h($e['note']) ?>" placeholder="Recommended"></label>
  </div>
  <div class="row3">
    <label>Logo URL (optional) <input type="url" name="logo_url" maxlength="500" value="<?= h(preg_match('~^https?://~i', (string) $e['logo_url']) ? $e['logo_url'] : '') ?>"></label>
    <label>…or upload a logo <input type="file" name="logo_file" accept="image/png,image/jpeg,image/webp"></label>
    <label>Display order <input type="number" name="sort_order" value="<?= (int) $e['sort_order'] ?>"></label>
  </div>
  <?php if ($e['logo_url']): ?><p class="row"><img class="mini" src="<?= h(upload_url($e['logo_url'])) ?>" alt=""> <label class="inline"><input type="checkbox" name="remove_logo" value="1"> Remove logo</label></p><?php endif; ?>
  <button class="btn btn-primary" type="submit">Save</button>
  <?php if ($edit): ?><a class="btn" href="brokers.php">Cancel</a><?php endif; ?>
</form>
<?php
admin_footer();
