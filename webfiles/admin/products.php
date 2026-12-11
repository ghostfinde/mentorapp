<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/student_commerce.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

function product_symbols_text(int $pid): string
{
    $lines = [];
    foreach (db_all('SELECT * FROM product_symbols WHERE product_id = ? ORDER BY name', [$pid]) as $s) {
        $lines[] = $s['name'] . ', ' . $s['description'] . ', ' . (float) $s['min_lot'] . ', ' . (float) $s['max_lot'];
    }
    return implode("\n", $lines);
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $id = post_int('id');
    $existing = $id > 0 ? db_one('SELECT * FROM products WHERE id = ? AND mentor_id = ?', [$id, $mid]) : null;
    if ($id > 0 && !$existing) {
        redirect('products.php');
    }

    if ($action === 'delete' && $existing) {
        if (db_val('SELECT 1 FROM licenses WHERE product_id = ? LIMIT 1', [$id])) {
            db_exec('UPDATE products SET active = 0 WHERE id = ?', [$id]);
            flash('info', 'This product has licences, so it was deactivated instead of deleted.');
        } else {
            delete_upload($existing['image_path']);
            delete_upload($existing['logo_path']);
            db_exec('DELETE FROM product_symbols WHERE product_id = ?', [$id]);
            db_exec('DELETE FROM signals WHERE product_id = ?', [$id]);
            db_exec('DELETE FROM products WHERE id = ?', [$id]);
            db_exec('UPDATE mentors SET default_product_id = NULL WHERE id = ? AND default_product_id = ?', [$mid, $id]);
            db_exec('UPDATE copier_tokens SET product_id = NULL WHERE mentor_id = ? AND product_id = ?', [$mid, $id]);
            flash('success', 'Product deleted.');
        }
        redirect('products.php');
    }

    if ($action === 'save') {
        $name = post_str('name', 100);
        $api = strtoupper(preg_replace('/[^A-Za-z0-9_-]/', '', post_str('api_code', 40)));
        if ($api === '') {
            $api = strtoupper(preg_replace('/[^A-Z0-9]/i', '', substr($mentor['code'], 0, 6))) . random_code(6);
        }
        if ($name === '') {
            flash('error', 'Product name is required.');
            redirect('products.php' . ($id ? '?edit=' . $id : ''));
        }
        $price = post_str('price', 40);
        if ($price !== '' && !preg_match('/\A[0-9]{1,8}(?:\.[0-9]{1,2})?\z/', $price)) {
            flash('error', 'Enter a valid rand-only licence price, or leave it blank.');
            redirect('products.php' . ($id ? '?edit=' . $id : ''));
        }
        try {
            $priceUsd = student_checkout_usd_price(post_str('price_usd', 40));
        } catch (DomainException $error) {
            flash('error', $error->getMessage());
            redirect('products.php' . ($id ? '?edit=' . $id : ''));
        }
        $dup = db_val('SELECT id FROM products WHERE api_code = ? AND id <> ?', [$api, $id]);
        if ($dup) {
            flash('error', 'That API code is already used (API codes are unique across the platform).');
            redirect('products.php' . ($id ? '?edit=' . $id : ''));
        }
        $image = $existing['image_path'] ?? null;
        $logo = $existing['logo_path'] ?? null;
        try {
            $ni = save_image_upload('image', 'products');
            if ($ni) {
                delete_upload($image);
                $image = $ni;
            }
            $nl = save_image_upload('logo', 'products');
            if ($nl) {
                delete_upload($logo);
                $logo = $nl;
            }
        } catch (RuntimeException $e) {
            flash('error', $e->getMessage());
        }
        $lotsMode = post_str('lots_mode', 10) === 'student' ? 'student' : 'mentor';
        $defLots = max(0.01, min(100, round(post_float('default_lots', 0.01), 2)));
        $expDays = max(0, min(3660, post_int('default_expiry_days', 365)));
        $vals = [$name, post_str('description', 5000) ?: null, $image, $logo, post_str('platform', 40) ?: 'MT5', $price === '' ? '0.00' : $price, $priceUsd, $api, post_bool('requires_subscription'), post_bool('active'),
                 $lotsMode, $defLots, $expDays, 1];
        if ($existing) {
            db_exec('UPDATE products SET name = ?, description = ?, image_path = ?, logo_path = ?, platform = ?, price = ?, price_usd = ?, api_code = ?, requires_subscription = ?, active = ?,
                     lots_mode = ?, default_lots = ?, default_expiry_days = ?, default_device_limit = ? WHERE id = ?', array_merge($vals, [$id]));
        } else {
            db_exec('INSERT INTO products (name, description, image_path, logo_path, platform, price, price_usd, api_code, requires_subscription, active, lots_mode, default_lots, default_expiry_days, default_device_limit, mentor_id, created_at)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)', array_merge($vals, [$mid, now()]));
            $id = db_insert_id();
        }
        if (post_bool('is_default') || !db_val('SELECT default_product_id FROM mentors WHERE id = ?', [$mid])) {
            db_exec('UPDATE mentors SET default_product_id = ? WHERE id = ?', [$id, $mid]);
        }
        // Symbols: "NAME, description, min_lot, max_lot" per line
        db_exec('DELETE FROM product_symbols WHERE product_id = ?', [$id]);
        foreach (preg_split('/\r?\n/', (string) post('symbols', '')) as $line) {
            $parts = array_map('trim', explode(',', $line));
            $sym = strtoupper(preg_replace('/[^A-Za-z0-9._#-]/', '', $parts[0] ?? ''));
            if ($sym === '') {
                continue;
            }
            $min = isset($parts[2]) && is_numeric($parts[2]) ? (float) $parts[2] : 0.01;
            $max = isset($parts[3]) && is_numeric($parts[3]) ? (float) $parts[3] : 100;
            db_exec('INSERT INTO product_symbols (product_id, name, description, min_lot, max_lot) VALUES (?, ?, ?, ?, ?)',
                [$id, substr($sym, 0, 40), substr($parts[1] ?? '', 0, 120) ?: null, $min, $max]);
        }
        flash('success', 'Product saved.');
        redirect('products.php');
    }
}

$rows = db_all('SELECT p.*, (SELECT COUNT(*) FROM licenses l WHERE l.product_id = p.id) lic, (SELECT COUNT(*) FROM signals s WHERE s.product_id = p.id) sig FROM products p WHERE p.mentor_id = ? ORDER BY p.id DESC', [$mid]);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM products WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$e = $edit ?: ['id' => 0, 'name' => '', 'description' => '', 'platform' => 'MT5', 'price' => '0.00', 'price_usd' => null, 'api_code' => '', 'requires_subscription' => 0, 'active' => 1, 'image_path' => null, 'logo_path' => null,
    'lots_mode' => 'mentor', 'default_lots' => '0.01', 'default_expiry_days' => 365];
$defaultPid = (int) $mentor['default_product_id'];
admin_header('Signal products / channels');
?>
<p class="muted">A product is a signal channel or robot. Students activate it with a licence key; the app polls its signals by API code.</p>
<details class="card admin-editor"<?= $edit ? ' open' : '' ?>>
  <summary><?= $edit ? 'Edit product' : 'Add a product' ?></summary>
  <form method="post" class="admin-editor-body" enctype="multipart/form-data">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <div class="row3">
      <label>Name (signals carry this name) <input type="text" name="name" maxlength="100" required value="<?= h($e['name']) ?>"></label>
      <label>API code (empty = generate) <input type="text" name="api_code" maxlength="40" value="<?= h($e['api_code']) ?>"></label>
      <label>Platform <input type="text" name="platform" maxlength="40" value="<?= h($e['platform']) ?>"></label>
    </div>
    <label>Description <textarea name="description" rows="3"><?= h($e['description']) ?></textarea></label>
    <div class="row3">
      <label>USD base price
        <input type="number" step="0.01" min="0" max="99999999.99" name="price_usd" value="<?= h($e['price_usd'] ?? '') ?>">
        <span class="muted small">Used to calculate the rand price at checkout.</span>
      </label>
      <label>Rand-only price
        <input type="number" step="0.01" min="0" max="99999999.99" name="price" value="<?= h($e['price']) ?>">
        <span class="muted small">Used when the USD base price is blank.</span>
      </label>
    </div>
    <div class="row3">
      <label>Main image <input type="file" name="image" accept="image/png,image/jpeg,image/webp"></label>
      <label>Logo <input type="file" name="logo" accept="image/png,image/jpeg,image/webp"></label>
    </div>
    <label>Symbols — one per line: <code>SYMBOL, description, min lot, max lot</code>
      <textarea name="symbols" rows="5" class="mono" placeholder="XAUUSD, Gold, 0.01, 50"><?= $edit ? h(product_symbols_text((int) $edit['id'])) : '' ?></textarea>
    </label>
    <div class="row3">
      <label>Trade volume for students
        <select name="lots_mode">
          <option value="mentor"<?= selected($e['lots_mode'], 'mentor') ?>>Use my volume (lots from the signal / MT5)</option>
          <option value="student"<?= selected($e['lots_mode'], 'student') ?>>Students use their own app lot settings</option>
        </select>
      </label>
      <label>Fallback lots when students use their own <input type="number" step="0.01" min="0.01" name="default_lots" value="<?= h($e['default_lots']) ?>"></label>
      <label class="inline"><input type="checkbox" name="is_default" value="1"<?= ((int) $e['id'] > 0 && (int) $e['id'] === $defaultPid) ? ' checked' : '' ?>> Default product (MT5 copier)</label>
    </div>
    <div class="row3">
      <label>Default licence validity (days, 0 = never) <input type="number" name="default_expiry_days" min="0" max="3660" value="<?= (int) $e['default_expiry_days'] ?>"></label>
    </div>
    <p class="muted small">"Students use their own": the app's per-symbol lot settings apply; students without settings trade the fallback lots.</p>
    <div class="row3">
      <label class="inline"><input type="checkbox" name="requires_subscription" value="1"<?= checked($e['requires_subscription']) ?>> Legacy keys require an active subscription</label>
      <label class="inline"><input type="checkbox" name="active" value="1"<?= checked($e['active']) ?>> Active</label>
    </div>
    <button class="btn btn-primary" type="submit">Save</button>
    <?php if ($edit): ?><a class="btn" href="products.php">Cancel</a><?php endif; ?>
  </form>
</details>
<div class="card">
  <div class="table-wrap"><table>
    <thead><tr><th></th><th>Name</th><th>API code</th><th>Platform</th><th>Student licence price</th><th>Volume</th><th>Licences</th><th>Signals</th><th>Legacy subscription rule</th><th>Active</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td><?php if ($r['logo_path'] || $r['image_path']): ?><img class="mini" src="<?= h(upload_url($r['logo_path'] ?: $r['image_path'])) ?>" alt=""><?php endif; ?></td>
        <td><?= h($r['name']) ?><?= (int) $r['id'] === $defaultPid ? ' <span class="badge ok">default</span>' : '' ?></td><td><code><?= h($r['api_code']) ?></code></td><td><?= h($r['platform']) ?></td>
        <td>
          <?php if ($r['price_usd'] !== null): ?>
            US$<?= h($r['price_usd']) ?> <span class="muted small">· Rand at checkout</span>
          <?php else: ?>
            <?= (float) $r['price'] > 0 ? h(money($r['price'])) : 'Checkout off' ?>
          <?php endif; ?>
        </td>
        <td class="small"><?= $r['lots_mode'] === 'student' ? "Student's own (" . h($r['default_lots']) . ')' : "Mentor's" ?></td>
        <td><a href="licenses.php?product=<?= (int) $r['id'] ?>"><?= (int) $r['lic'] ?></a></td><td><?= (int) $r['sig'] ?></td>
        <td><?= $r['requires_subscription'] ? 'Yes' : 'No' ?></td><td><?= $r['active'] ? 'Yes' : 'No' ?></td>
        <td class="nowrap"><a class="btn btn-sm" href="?edit=<?= (int) $r['id'] ?>">Edit</a>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Delete this product and its signals?">Delete</button></form></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="11" class="muted">No products yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<?php
admin_footer();
