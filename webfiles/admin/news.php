<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$cats = ['update' => 'Update', 'analysis' => 'Analysis', 'news' => 'News', 'event' => 'Event'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $id = post_int('id');
    $item = $id > 0 ? db_one('SELECT * FROM news WHERE id = ? AND mentor_id = ?', [$id, $mid]) : null;
    if ($action === 'save') {
        $title = post_str('title', 160);
        $body = trim((string) post('body', ''));
        $cat = post_str('category', 10);
        $impact = post_str('impact', 10);
        $link = post_str('link_url', 500);
        if ($title === '' || $body === '') {
            flash('error', 'Title and text are required.');
            redirect('news.php' . ($item ? '?edit=' . $id : ''));
        }
        if (!isset($cats[$cat])) {
            $cat = 'update';
        }
        $impact = in_array($impact, ['low', 'medium', 'high'], true) ? $impact : null;
        $link = is_valid_url($link) ? $link : null;
        $image = $item['image_url'] ?? null;
        if (post_bool('remove_image') && $image) {
            delete_upload($image);
            $image = null;
        }
        try {
            $ni = save_image_upload('image', 'news');
            if ($ni) {
                delete_upload($image);
                $image = $ni;
            }
        } catch (RuntimeException $e) {
            flash('error', $e->getMessage());
        }
        $vals = [$title, substr($body, 0, 20000), $image, $link, $cat, $impact, post_bool('published')];
        if ($item) {
            db_exec('UPDATE news SET title = ?, body = ?, image_url = ?, link_url = ?, category = ?, impact = ?, published = ? WHERE id = ?', array_merge($vals, [$id]));
        } else {
            db_exec('INSERT INTO news (title, body, image_url, link_url, category, impact, published, mentor_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)', array_merge($vals, [$mid, now()]));
        }
        flash('success', 'News saved.');
    } elseif ($action === 'delete' && $item) {
        delete_upload($item['image_url']);
        db_exec('DELETE FROM news WHERE id = ?', [$id]);
        flash('success', 'News deleted.');
    }
    redirect('news.php');
}

$rows = db_all('SELECT * FROM news WHERE mentor_id = ? ORDER BY id DESC LIMIT 100', [$mid]);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM news WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$e = $edit ?: ['id' => 0, 'title' => '', 'body' => '', 'image_url' => null, 'link_url' => '', 'category' => 'update', 'impact' => '', 'published' => 1];
admin_header('News');
?>
<details class="card admin-editor"<?= $edit ? ' open' : '' ?>>
  <summary><?= $edit ? 'Edit post' : 'New post' ?></summary>
  <form method="post" class="admin-editor-body" enctype="multipart/form-data">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <label>Title <input type="text" name="title" maxlength="160" required value="<?= h($e['title']) ?>"></label>
    <label>Text <textarea name="body" rows="6" required><?= h($e['body']) ?></textarea></label>
    <div class="row3">
      <label>Category <select name="category"><?php foreach ($cats as $k => $v): ?><option value="<?= $k ?>"<?= selected($e['category'], $k) ?>><?= $v ?></option><?php endforeach; ?></select></label>
      <label>Impact <select name="impact"><option value="">—</option><?php foreach (['low', 'medium', 'high'] as $i): ?><option value="<?= $i ?>"<?= selected($e['impact'], $i) ?>><?= ucfirst($i) ?></option><?php endforeach; ?></select></label>
      <label>Link (optional) <input type="url" name="link_url" maxlength="500" value="<?= h($e['link_url']) ?>"></label>
    </div>
    <div class="row3">
      <label>Image <input type="file" name="image" accept="image/png,image/jpeg,image/webp"></label>
      <?php if ($e['image_url']): ?><label class="inline"><input type="checkbox" name="remove_image" value="1"> Remove current image</label><?php endif; ?>
      <label class="inline"><input type="checkbox" name="published" value="1"<?= checked($e['published']) ?>> Published</label>
    </div>
    <button class="btn btn-primary" type="submit">Save</button>
    <?php if ($edit): ?><a class="btn" href="news.php">Cancel</a><?php endif; ?>
  </form>
</details>
<div class="card">
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Title</th><th>Category</th><th>Impact</th><th>Published</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td class="small nowrap"><?= h($r['created_at']) ?></td><td><?= h($r['title']) ?></td><td><?= h($r['category']) ?></td><td><?= h($r['impact'] ?: '—') ?></td>
        <td><?= $r['published'] ? 'Yes' : 'Draft' ?></td>
        <td class="nowrap"><a class="btn btn-sm" href="?edit=<?= (int) $r['id'] ?>">Edit</a>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Delete this post?">Delete</button></form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="6" class="muted">No news yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<?php
admin_footer();
