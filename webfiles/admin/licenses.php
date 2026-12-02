<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$admin = current_admin();
$super = is_super();
$mid = (int) $mentor['id'];
$products = db_all('SELECT id, name, default_expiry_days, default_device_limit FROM products WHERE mentor_id = ? ORDER BY name', [$mid]);

/** Filters shared by the list and the CSV export. */
function licence_filters(int $mid): array
{
    $pf = (int) ($_GET['product'] ?? 0);
    $q = clean_str($_GET['q'] ?? '', 100);
    $ref = clean_str($_GET['ref'] ?? '', 40);
    $un = !empty($_GET['unassigned']);
    $sql = 'SELECT l.*, p.name AS product_name, (SELECT COUNT(*) FROM license_devices d WHERE d.license_id = l.id) devices
            FROM licenses l JOIN products p ON p.id = l.product_id WHERE l.mentor_id = ?';
    $params = [$mid];
    if ($pf > 0) {
        $sql .= ' AND l.product_id = ?';
        $params[] = $pf;
    }
    if ($ref !== '') {
        $sql .= ' AND l.purchase_ref = ?';
        $params[] = $ref;
    }
    if ($un) {
        $sql .= " AND (l.user_email IS NULL OR l.user_email = '') AND (l.user_name IS NULL OR l.user_name = '')";
    }
    if ($q !== '') {
        $sql .= ' AND (l.license_key LIKE ? OR l.user_email LIKE ? OR l.user_name LIKE ?)';
        array_push($params, "%$q%", "%$q%", "%$q%");
    }
    return [$sql, $params, ['product' => $pf ?: null, 'q' => $q, 'ref' => $ref, 'unassigned' => $un ? 1 : null]];
}

if (isset($_GET['export'])) {
    [$sql, $params] = licence_filters($mid);
    $rows = db_all($sql . ' ORDER BY l.id DESC', $params);
    header('Content-Type: text/csv; charset=utf-8');
    header('Content-Disposition: attachment; filename="licences-' . $mentor['code'] . '-' . date('Ymd') . '.csv"');
    $out = fopen('php://output', 'w');
    fputcsv($out, ['license_key', 'product', 'student_name', 'student_email', 'expires', 'device_limit', 'devices_used', 'status', 'source', 'purchase_ref', 'bought_on', 'created_at']);
    foreach ($rows as $r) {
        $line = [$r['license_key'], $r['product_name'], $r['user_name'], $r['user_email'], $r['expires_at'], $r['device_limit'], $r['devices'], $r['status'], $r['source'], $r['purchase_ref'], $r['purchased_at'], $r['created_at']];
        fputcsv($out, array_map(function ($v) {
            $v = (string) $v;
            return ($v !== '' && strpos('=+-@', $v[0]) !== false) ? "'" . $v : $v;
        }, $line));
    }
    fclose($out);
    exit;
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $id = post_int('id');
    $lic = $id > 0 ? db_one('SELECT * FROM licenses WHERE id = ? AND mentor_id = ?', [$id, $mid]) : null;

    if ($action === 'save') {
        $pid = post_int('product_id');
        if (!db_val('SELECT id FROM products WHERE id = ? AND mentor_id = ?', [$pid, $mid])) {
            flash('error', 'Choose a product.');
            redirect('licenses.php');
        }
        $email = strtolower(post_str('user_email', 190));
        if ($email !== '' && !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            flash('error', 'Email is not valid.');
            redirect('licenses.php' . ($lic ? '?edit=' . $id : ''));
        }
        $exp = post_str('expires_at', 10);
        $exp = preg_match('/^\d{4}-\d{2}-\d{2}$/', $exp) ? $exp : null;
        $limit = max(1, min(100, post_int('device_limit', 1)));
        $name = post_str('user_name', 120);
        $note = post_str('note', 160);
        $uid = $email !== '' ? db_val('SELECT id FROM users WHERE email = ?', [$email]) : null;
        if ($lic) {
            // Editing an existing key (e.g. assigning a bought key to a student) is free.
            db_exec('UPDATE licenses SET product_id = ?, user_name = ?, user_email = ?, user_id = ?, expires_at = ?, device_limit = ?, note = ? WHERE id = ?',
                [$pid, $name ?: null, $email ?: null, $uid, $exp, $limit, $note ?: null, $id]);
            flash('success', 'Licence updated.');
            redirect('licenses.php');
        }
        $count = max(1, min(200, post_int('count', 1)));
        $custom = strtoupper(preg_replace('/[^A-Za-z0-9-]/', '', post_str('license_key', 64)));
        $owner = ['name' => $name ?: null, 'email' => $email ?: null, 'user_id' => $uid, 'note' => $note ?: null, 'custom_key' => $count === 1 && $custom !== '' ? $custom : null];

        $pdo = db();
        $pdo->beginTransaction();
        if (!$super) {
            // Mentors spend one licence credit per key (buy credits on the Billing page).
            if (!mentor_credit_change($mid, 'licence', -$count, 'issue', null, $count . ' key(s) issued manually', (int) $admin['id'])) {
                $pdo->rollBack();
                flash('error', 'You need ' . $count . ' licence credit(s) but have ' . mentor_credits($mid)['licence'] . '. Buy licence keys on the Billing page.');
                redirect('licenses.php');
            }
        }
        $made = licences_generate($mentor, $pid, $count, $exp, $limit, $super ? 'admin' : 'credit', null, $owner);
        if (!$super && count($made) < $count) {
            mentor_credit_change($mid, 'licence', $count - count($made), 'refund', null, 'Keys that could not be created', (int) $admin['id']);
        }
        $pdo->commit();
        if (!$made) {
            flash('error', 'That licence key already exists.');
        } else {
            flash('success', 'Created ' . count($made) . ' licence(s): ' . implode(', ', array_slice($made, 0, 10)) . (count($made) > 10 ? ' …' : ''));
        }
        redirect('licenses.php');
    }
    if ($lic && $action === 'revoke') {
        db_exec("UPDATE licenses SET status = 'revoked' WHERE id = ?", [$id]);
        flash('success', 'Licence revoked.');
    }
    if ($lic && $action === 'restore') {
        db_exec("UPDATE licenses SET status = 'active' WHERE id = ?", [$id]);
        flash('success', 'Licence restored.');
    }
    if ($lic && $action === 'reset_devices') {
        db_exec('DELETE FROM license_devices WHERE license_id = ?', [$id]);
        flash('success', 'Devices reset. The student can activate on a new phone.');
    }
    if ($lic && $action === 'delete' && $super) {
        db_exec('DELETE FROM license_devices WHERE license_id = ?', [$id]);
        db_exec('DELETE FROM message_states WHERE viewer_key = ?', ['l' . $id]);
        db_exec('DELETE FROM licenses WHERE id = ?', [$id]);
        flash('success', 'Licence deleted.');
    }
    redirect('licenses.php');
}

[$limit, $offset, $page] = pager(50);
[$sql, $params, $query] = licence_filters($mid);
$rows = db_all($sql . ' ORDER BY l.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM licenses WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$credits = mentor_credits($mid)['licence'];
$firstProduct = $products[0] ?? ['id' => 0, 'default_expiry_days' => 365, 'default_device_limit' => 1];
$e = $edit ?: ['id' => 0, 'product_id' => (int) ($query['product'] ?? 0) ?: $firstProduct['id'], 'license_key' => '', 'user_name' => '', 'user_email' => '',
    'expires_at' => (int) $firstProduct['default_expiry_days'] > 0 ? date('Y-m-d', time() + (int) $firstProduct['default_expiry_days'] * 86400) : '',
    'device_limit' => (int) $firstProduct['default_device_limit'], 'note' => ''];
$exportQuery = http_build_query(array_filter(array_merge($query, ['export' => 1])));
admin_header('Licence keys');
?>
<div class="stats">
  <div class="stat"><div class="stat-v"><?= (int) $credits ?></div><div class="stat-l">Licence credits left<?= $super ? ' (super admin issues for free)' : '' ?></div></div>
  <div class="stat"><div class="stat-v"><?= (int) db_val("SELECT COUNT(*) FROM licenses WHERE mentor_id = ? AND (user_email IS NULL OR user_email = '') AND (user_name IS NULL OR user_name = '') AND status = 'active'", [$mid]) ?></div><div class="stat-l">Unassigned keys</div></div>
  <div class="stat"><a class="btn btn-primary" href="billing.php">Buy licence keys (<?= money(licence_price()) ?> each)</a></div>
</div>
<?php if (!$products): ?>
  <div class="alert alert-info">Create a <a href="products.php">product</a> first.</div>
<?php elseif ($edit || $super || $credits > 0): ?>
<form method="post" class="card">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
  <h2><?= $edit ? 'Edit / assign licence ' . h($edit['license_key']) : 'Issue licences' . ($super ? '' : ' (1 credit each)') ?></h2>
  <div class="row3">
    <label>Product <select name="product_id" required><?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($e['product_id'], $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select></label>
    <label>Student name <input type="text" name="user_name" maxlength="120" value="<?= h($e['user_name']) ?>"></label>
    <label>Student email <input type="email" name="user_email" maxlength="190" value="<?= h($e['user_email']) ?>"></label>
  </div>
  <div class="row3">
    <label>Expires (empty = never) <input type="date" name="expires_at" value="<?= h($e['expires_at']) ?>"></label>
    <label>Device limit <input type="number" name="device_limit" min="1" max="100" value="<?= (int) $e['device_limit'] ?>"></label>
    <label>Note <input type="text" name="note" maxlength="160" value="<?= h($e['note']) ?>"></label>
  </div>
  <?php if (!$edit): ?>
  <div class="row3">
    <label>How many <input type="number" name="count" min="1" max="<?= $super ? 200 : max(1, min(200, $credits)) ?>" value="1"></label>
    <label>Custom key (only when creating 1; empty = random) <input type="text" name="license_key" maxlength="64"></label>
  </div>
  <?php endif; ?>
  <button class="btn btn-primary" type="submit"><?= $edit ? 'Save' : 'Create' ?></button>
  <?php if ($edit): ?><a class="btn" href="licenses.php">Cancel</a><?php endif; ?>
</form>
<?php else: ?>
  <div class="alert alert-info">You have no licence credits. <a href="billing.php">Buy licence keys</a> — they are generated automatically after payment, then assign them to students below.</div>
<?php endif; ?>

<div class="card">
  <form method="get" class="row">
    <select name="product"><option value="0">All products</option><?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($query['product'] ?? 0, $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select>
    <input type="text" name="q" value="<?= h($query['q']) ?>" placeholder="Key, email or name">
    <input type="text" name="ref" value="<?= h($query['ref']) ?>" placeholder="Purchase ref (MP-…)">
    <label class="inline"><input type="checkbox" name="unassigned" value="1"<?= $query['unassigned'] ? ' checked' : '' ?>> Unassigned only</label>
    <button class="btn btn-sm" type="submit">Filter</button>
    <a class="btn btn-sm" href="?<?= h($exportQuery) ?>">Export CSV</a>
  </form>
  <div class="table-wrap"><table>
    <thead><tr><th>Key</th><th>Product</th><th>Student</th><th>Expires</th><th>Devices</th><th>Status</th><th>Bought on / ref</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r):
        $expired = $r['expires_at'] && strtotime($r['expires_at'] . ' 23:59:59') < time(); ?>
      <tr>
        <td><code><?= h($r['license_key']) ?></code></td><td class="small"><?= h($r['product_name']) ?></td>
        <td class="small"><?= $r['user_name'] || $r['user_email'] ? h($r['user_name']) . '<br><span class="muted">' . h($r['user_email']) . '</span>' : '<span class="badge">unassigned</span>' ?></td>
        <td class="small"><?= h($r['expires_at'] ?: 'Never') ?></td><td><?= (int) $r['devices'] ?> / <?= (int) $r['device_limit'] ?></td>
        <td><span class="badge <?= $r['status'] === 'active' && !$expired ? 'ok' : 'bad' ?>"><?= $r['status'] === 'revoked' ? 'Revoked' : ($expired ? 'Expired' : 'Active') ?></span></td>
        <td class="small"><?php if ($r['purchase_ref']): ?><?= h(substr((string) $r['purchased_at'], 0, 10)) ?><br><a href="?ref=<?= h(rawurlencode($r['purchase_ref'])) ?>"><code><?= h($r['purchase_ref']) ?></code></a>
          <?php else: ?><span class="muted"><?= h($r['source']) ?> · <?= h(substr($r['created_at'], 0, 10)) ?></span><?php endif; ?></td>
        <td class="nowrap">
          <a class="btn btn-sm" href="?edit=<?= (int) $r['id'] ?>"><?= $r['user_email'] || $r['user_name'] ? 'Edit' : 'Assign' ?></a>
          <?php $acts = $r['status'] === 'active' ? ['reset_devices' => 'Reset devices', 'revoke' => 'Revoke'] : ['restore' => 'Restore'];
          if ($super && $r['status'] !== 'active') { $acts['delete'] = 'Delete'; }
          foreach ($acts as $act => $label): ?>
            <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="<?= h($act) ?>"><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
              <button class="btn btn-sm<?= in_array($act, ['revoke', 'delete'], true) ? ' btn-danger' : '' ?>" data-confirm="<?= h($label) ?>?"><?= h($label) ?></button></form>
          <?php endforeach; ?>
        </td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="8" class="muted">No licences.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit, array_filter($query)) ?>
</div>
<?php
admin_footer();
