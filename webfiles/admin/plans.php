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
        $days = post_int('days');
        $price = round(post_float('price_zar'), 2);
        if ($name === '' || $days <= 0 || $days > 3660 || $price < 5) {
            flash('error', 'Enter a name, the number of days and a price of at least R5.');
            redirect('plans.php' . ($id ? '?edit=' . $id : ''));
        }
        $desc = post_str('description', 255);
        $vals = [$name, $days, $price, $desc !== '' ? $desc : null, post_bool('active'), post_int('sort_order')];
        if ($id > 0) {
            db_exec('UPDATE subscription_plans SET name = ?, days = ?, price_zar = ?, description = ?, active = ?, sort_order = ? WHERE id = ? AND mentor_id = ?', array_merge($vals, [$id, $mid]));
        } else {
            db_exec('INSERT INTO subscription_plans (name, days, price_zar, description, active, sort_order, mentor_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)', array_merge($vals, [$mid, now()]));
        }
        mentor_touch($mid);
        flash('success', 'Plan saved.');
    } elseif ($action === 'delete') {
        db_exec('DELETE FROM subscription_plans WHERE id = ? AND mentor_id = ?', [$id, $mid]);
        mentor_touch($mid);
        flash('success', 'Plan deleted. Existing subscribers keep their access until it expires.');
    }
    redirect('plans.php');
}

$rows = db_all('SELECT * FROM subscription_plans WHERE mentor_id = ? ORDER BY sort_order, price_zar', [$mid]);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM subscription_plans WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$e = $edit ?: ['id' => 0, 'name' => '', 'days' => 30, 'price_zar' => '299.00', 'description' => '', 'active' => 1, 'sort_order' => count($rows) + 1];
admin_header('Subscription plans');
?>
<p class="muted">A subscription unlocks signals, the AI bot and Pair Analysis in the app. Buying again extends from the current expiry.</p>
<details class="card admin-editor"<?= $edit ? ' open' : '' ?>>
  <summary><?= $edit ? 'Edit plan' : 'Add a plan' ?></summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <div class="row3">
      <label>Name <input type="text" name="name" maxlength="80" required value="<?= h($e['name']) ?>"></label>
      <label>Days of access <input type="number" name="days" min="1" required value="<?= (int) $e['days'] ?>"></label>
      <label>Price (ZAR) <input type="number" name="price_zar" min="5" step="0.01" required value="<?= h($e['price_zar']) ?>"></label>
    </div>
    <label>Description <input type="text" name="description" maxlength="255" value="<?= h($e['description']) ?>"></label>
    <div class="row3">
      <label>Display order <input type="number" name="sort_order" value="<?= (int) $e['sort_order'] ?>"></label>
      <label class="inline"><input type="checkbox" name="active" value="1"<?= checked($e['active']) ?>> Active (for sale)</label>
    </div>
    <button class="btn btn-primary" type="submit">Save</button>
    <?php if ($edit): ?><a class="btn" href="plans.php">Cancel</a><?php endif; ?>
  </form>
</details>
<div class="card">
  <div class="table-wrap"><table>
    <thead><tr><th>Order</th><th>Name</th><th>Days</th><th>Price</th><th>Description</th><th>Active</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td><?= (int) $r['sort_order'] ?></td><td><?= h($r['name']) ?></td><td><?= (int) $r['days'] ?></td><td><?= money($r['price_zar']) ?></td>
        <td class="muted small"><?= h($r['description']) ?></td><td><?= $r['active'] ? 'Yes' : 'No' ?></td>
        <td class="nowrap"><a class="btn btn-sm" href="?edit=<?= (int) $r['id'] ?>">Edit</a>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Delete this plan?">Delete</button></form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="7" class="muted">No plans yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<?php
admin_footer();
