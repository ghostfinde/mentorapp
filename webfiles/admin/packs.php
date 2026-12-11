<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/student_commerce.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $id = post_int('id');
    if ($action === 'save') {
        $name = post_str('name', 80);
        $scans = post_int('scans');
        $price = round(post_float('price_zar'), 2);
        if ($name === '' || $scans <= 0 || $scans > 100000) {
            flash('error', 'Enter a name and a pack size from 1 to 100,000 scans.');
            redirect('packs.php' . ($id ? '?edit=' . $id : ''));
        }
        try {
            $priceUsd = student_checkout_usd_price(post_str('price_usd', 40));
        } catch (DomainException $error) {
            flash('error', $error->getMessage());
            redirect('packs.php' . ($id ? '?edit=' . $id : ''));
        }
        if (!is_finite($price) || $price < 0 || $price > 99999999.99 || ($priceUsd === null && $price < 5)) {
            flash('error', 'Set a USD base price or a rand-only price of at least R5.');
            redirect('packs.php' . ($id ? '?edit=' . $id : ''));
        }
        $vals = [$name, $scans, $price, $priceUsd, post_bool('popular'), post_bool('active'), post_int('sort_order')];
        if ($id > 0) {
            db_exec('UPDATE scan_packs SET name = ?, scans = ?, price_zar = ?, price_usd = ?, popular = ?, active = ?, sort_order = ? WHERE id = ? AND mentor_id = ?', array_merge($vals, [$id, $mid]));
        } else {
            db_exec('INSERT INTO scan_packs (name, scans, price_zar, price_usd, popular, active, sort_order, mentor_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)', array_merge($vals, [$mid, now()]));
        }
        mentor_touch($mid);
        flash('success', 'Scan pack saved.');
    } elseif ($action === 'delete') {
        db_exec('DELETE FROM scan_packs WHERE id = ? AND mentor_id = ?', [$id, $mid]);
        mentor_touch($mid);
        flash('success', 'Scan pack deleted. Past payments keep their record.');
    }
    redirect('packs.php');
}

$rows = db_all('SELECT * FROM scan_packs WHERE mentor_id = ? ORDER BY sort_order, price_zar', [$mid]);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM scan_packs WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$e = $edit ?: ['id' => 0, 'name' => '', 'scans' => 20, 'price_zar' => null, 'price_usd' => null, 'popular' => 0, 'active' => 1, 'sort_order' => count($rows) + 1];
admin_header('Scan packs');
?>
<div class="row">
  <a class="btn btn-primary" href="pack_checkout.php">Payment methods &amp; terms</a>
  <a class="btn" href="pack_orders.php?kind=scan">Scan pack purchases</a>
</div>
<details class="card admin-editor"<?= $edit ? ' open' : '' ?>>
  <summary><?= $edit ? 'Edit pack' : 'Add a pack' ?></summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <div class="row3">
      <label>Name <input type="text" name="name" maxlength="80" required value="<?= h($e['name']) ?>"></label>
      <label>Scans <input type="number" name="scans" min="1" required value="<?= (int) $e['scans'] ?>"></label>
      <label>USD base price <input type="number" name="price_usd" min="0" max="99999999.99" step="0.01" value="<?= h($e['price_usd'] ?? '') ?>"></label>
    </div>
    <div class="row3">
      <label>Rand-only price <input type="number" name="price_zar" min="0" max="99999999.99" step="0.01" value="<?= h($e['price_zar'] ?? '') ?>">
        <span class="muted small">Used when the USD base price is blank.</span>
      </label>
      <label>Display order <input type="number" name="sort_order" value="<?= (int) $e['sort_order'] ?>"></label>
      <label class="inline"><input type="checkbox" name="popular" value="1"<?= checked($e['popular']) ?>> Mark as popular</label>
      <label class="inline"><input type="checkbox" name="active" value="1"<?= checked($e['active']) ?>> Active (for sale)</label>
    </div>
    <button class="btn btn-primary" type="submit">Save</button>
    <?php if ($edit): ?><a class="btn" href="packs.php">Cancel</a><?php endif; ?>
  </form>
</details>
<div class="card">
  <div class="table-wrap"><table>
    <thead><tr><th>Order</th><th>Name</th><th>Scans</th><th>Price</th><th>Per scan</th><th>Popular</th><th>Active</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td><?= (int) $r['sort_order'] ?></td><td><?= h($r['name']) ?></td><td><?= (int) $r['scans'] ?></td>
        <?php $usdBase = $r['price_usd'] !== null; ?>
        <td><?= $usdBase ? 'US$' . h($r['price_usd']) : money($r['price_zar']) ?><?= $usdBase ? ' <span class="muted small">· Rand at checkout</span>' : '' ?></td>
        <td class="muted"><?= $usdBase ? 'US$' . number_format((float) $r['price_usd'] / max(1, $r['scans']), 2, '.', '') : money($r['price_zar'] / max(1, $r['scans'])) ?></td>
        <td><?= $r['popular'] ? '&#9733;' : '' ?></td><td><?= $r['active'] ? 'Yes' : 'No' ?></td>
        <td class="nowrap"><a class="btn btn-sm" href="?edit=<?= (int) $r['id'] ?>">Edit</a>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Delete this pack?">Delete</button></form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="8" class="muted">No scan packs yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<?php
admin_footer();
