<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$admin = current_admin();
$super = is_super();
$mid = (int) $mentor['id'];
$products = db_all('SELECT id, name, default_expiry_days FROM products WHERE mentor_id = ? ORDER BY name', [$mid]);

/** Filters shared by the list and the CSV export. */
function licence_filters(int $mid): array
{
    $pf = (int) ($_GET['product'] ?? 0);
    $q = clean_str($_GET['q'] ?? '', 100);
    $ref = clean_str($_GET['ref'] ?? '', 40);
    $un = !empty($_GET['unassigned']);
    $sql = 'SELECT l.*, p.name AS product_name, EXISTS(SELECT 1 FROM license_devices d WHERE d.license_id = l.id) devices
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
        $line = [$r['license_key'], $r['product_name'], $r['user_name'], $r['user_email'], $r['expires_at'], 1, $r['devices'], $r['status'], $r['source'], $r['purchase_ref'], $r['purchased_at'], $r['created_at']];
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
        $name = post_str('user_name', 120);
        $note = post_str('note', 160);
        $uid = $email !== '' ? db_val('SELECT id FROM users WHERE email = ?', [$email]) : null;
        if ($lic) {
            // Editing an existing key (e.g. assigning a bought key to a student) is free.
            db_exec('UPDATE licenses SET product_id = ?, user_name = ?, user_email = ?, user_id = ?, expires_at = ?, device_limit = 1, note = ? WHERE id = ?',
                [$pid, $name ?: null, $email ?: null, $uid, $exp, $note ?: null, $id]);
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
        $made = licences_generate($mentor, $pid, $count, $exp, $super ? 'admin' : 'credit', null, $owner);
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
        flash('error', 'The first device stays linked to this licence. Issue a new key for a different device.');
    }
    if ($lic && $action === 'delete' && $super) {
        $deleted = db_exec("DELETE FROM licenses WHERE id = ? AND mentor_id = ? AND status = 'revoked'
            AND NOT EXISTS (SELECT 1 FROM license_devices WHERE license_id = ?)", [$id, $mid, $id]);
        if ($deleted) {
            db_exec('DELETE FROM message_states WHERE viewer_key = ?', ['l' . $id]);
            flash('success', 'Licence deleted.');
        } else {
            flash('error', 'Only revoked licences that have never been activated can be deleted.');
        }
    }
    redirect('licenses.php');
}

[$limit, $offset, $page] = pager(50);
[$sql, $params, $query] = licence_filters($mid);
$rows = db_all($sql . ' ORDER BY l.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params);
$edit = isset($_GET['edit']) ? db_one('SELECT * FROM licenses WHERE id = ? AND mentor_id = ?', [(int) $_GET['edit'], $mid]) : null;
$credits = mentor_credits($mid)['licence'];
$firstProduct = $products[0] ?? ['id' => 0, 'default_expiry_days' => 365];
$e = $edit ?: ['id' => 0, 'product_id' => (int) ($query['product'] ?? 0) ?: $firstProduct['id'], 'license_key' => '', 'user_name' => '', 'user_email' => '',
    'expires_at' => (int) $firstProduct['default_expiry_days'] > 0 ? date('Y-m-d', time() + (int) $firstProduct['default_expiry_days'] * 86400) : '',
    'note' => ''];
$exportQuery = http_build_query(array_filter(array_merge($query, ['export' => 1])));
admin_header('Licence keys', ['assets/records.css']);
?>
<div class="stats licence-summary">
  <div class="stat"><div class="stat-v"><?= (int) $credits ?></div><div class="stat-l">Licence credits left<?= $super ? ' (super admin issues for free)' : '' ?></div></div>
  <div class="stat"><div class="stat-v"><?= (int) db_val("SELECT COUNT(*) FROM licenses WHERE mentor_id = ? AND (user_email IS NULL OR user_email = '') AND (user_name IS NULL OR user_name = '') AND status = 'active'", [$mid]) ?></div><div class="stat-l">Unassigned keys</div></div>
  <a class="btn" href="billing.php?buy=licences">Buy licence keys</a>
</div>
<?php if (!$products): ?>
  <div class="alert alert-info">Create a <a href="products.php">product</a> first.</div>
<?php elseif ($edit || $super || $credits > 0): ?>
<details class="card admin-editor"<?= $edit ? ' open' : '' ?>>
  <summary><?= $edit ? 'Edit / assign licence ' . h($edit['license_key']) : 'Issue licences' . ($super ? '' : ' (1 credit each)') ?></summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <div class="row3">
      <label>Product <select name="product_id" required><?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($e['product_id'], $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select></label>
      <label>Student name <input type="text" name="user_name" maxlength="120" value="<?= h($e['user_name']) ?>"></label>
      <label>Student email <input type="email" name="user_email" maxlength="190" value="<?= h($e['user_email']) ?>"></label>
    </div>
    <div class="row3">
      <label>Expires (empty = never) <input type="date" name="expires_at" value="<?= h($e['expires_at']) ?>"></label>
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
</details>
<?php else: ?>
  <div class="alert alert-info">You have no licence credits. <a href="billing.php?buy=licences">Buy licence keys</a> — they are generated automatically after payment, then assign them to students below.</div>
<?php endif; ?>

<div class="record-results">
  <p class="muted small">Each key stays linked to the first device it activates on.</p>
  <div class="record-toolbar">
    <details class="card admin-editor record-filter-panel">
      <summary>Filter keys<?= array_filter($query) ? ' (active)' : '' ?></summary>
      <form method="get" class="row admin-editor-body record-filters">
        <select name="product" aria-label="Product"><option value="0">All products</option><?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($query['product'] ?? 0, $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select>
        <input type="text" name="q" value="<?= h($query['q']) ?>" placeholder="Key, email or name" aria-label="Search keys, emails or names">
        <input type="text" name="ref" value="<?= h($query['ref']) ?>" placeholder="Purchase reference" aria-label="Purchase reference">
        <label class="inline"><input type="checkbox" name="unassigned" value="1"<?= $query['unassigned'] ? ' checked' : '' ?>> Unassigned only</label>
        <button class="btn btn-sm" type="submit">Apply filters</button>
        <?php if (array_filter($query)): ?><a class="btn btn-sm" href="licenses.php">Clear filters</a><?php endif; ?>
      </form>
    </details>
    <a class="btn" href="?<?= h($exportQuery) ?>">Export CSV</a>
  </div>
  <ul class="record-list" role="list" aria-label="Licence keys">
    <?php foreach ($rows as $licence):
        $expired = $licence['expires_at'] && strtotime($licence['expires_at'] . ' 23:59:59') < time();
        $active = $licence['status'] === 'active';
        $assigned = $licence['user_email'] || $licence['user_name'];
        $status = !$active ? 'Revoked' : ($expired ? 'Expired' : 'Active');
        $actions = $active ? ['revoke' => 'Revoke'] : ['restore' => 'Restore'];
        if ($super && !$active && !$licence['devices']) {
            $actions['delete'] = 'Delete';
        }
    ?>
      <li class="record-item">
        <div class="record-identity">
          <h2><code><?= h($licence['license_key']) ?></code></h2>
          <div class="record-meta"><?= h($licence['product_name']) ?></div>
          <div class="record-status"><span class="badge<?= $active && !$expired ? ' ok' : ' bad' ?>"><?= h($status) ?></span></div>
        </div>

        <div class="record-actions">
          <a class="btn btn-primary" href="?edit=<?= (int) $licence['id'] ?>" aria-label="<?= $assigned ? 'Edit' : 'Assign' ?> key <?= h($licence['license_key']) ?>"><?= $assigned ? 'Edit' : 'Assign' ?></a>
          <details class="record-more">
            <summary class="btn" aria-label="More actions for key <?= h($licence['license_key']) ?>">More</summary>
            <div class="record-menu">
              <?php foreach ($actions as $action => $label): ?>
                <form method="post">
                  <?= csrf_field() ?>
                  <input type="hidden" name="action" value="<?= h($action) ?>">
                  <input type="hidden" name="id" value="<?= (int) $licence['id'] ?>">
                  <button type="submit"<?= in_array($action, ['revoke', 'delete'], true) ? ' class="record-danger"' : '' ?> data-confirm="<?= h($label) ?>?"><?= h($label) ?></button>
                </form>
              <?php endforeach; ?>
            </div>
          </details>
        </div>

        <dl class="record-metrics record-licence-metrics">
          <div>
            <dt>Student</dt>
            <dd>
              <?php if (!$assigned): ?>Unassigned
              <?php else: ?>
                <?= h($licence['user_name'] ?: $licence['user_email']) ?>
                <?php if ($licence['user_name'] && $licence['user_email']): ?><span class="record-secondary"><?= h($licence['user_email']) ?></span><?php endif; ?>
              <?php endif; ?>
            </dd>
          </div>
          <div><dt>Expires</dt><dd><?= h($licence['expires_at'] ?: 'Never') ?></dd></div>
          <div><dt>Device</dt><dd><?= $licence['devices'] ? 'First device linked' : 'Not activated' ?></dd></div>
          <div>
            <?php if ($licence['purchase_ref']): ?>
              <dt>Purchased</dt>
              <dd>
                <?= h(substr((string) $licence['purchased_at'], 0, 10)) ?>
                <a class="record-secondary" href="?ref=<?= h(rawurlencode($licence['purchase_ref'])) ?>"><?= h($licence['purchase_ref']) ?></a>
              </dd>
            <?php else: ?>
              <dt>Issued</dt>
              <dd><?= h(substr($licence['created_at'], 0, 10)) ?><span class="record-secondary"><?= h($licence['source']) ?></span></dd>
            <?php endif; ?>
          </div>
        </dl>
      </li>
    <?php endforeach; ?>
    <?php if (!$rows): ?><li class="record-empty muted">No licences match these filters.</li><?php endif; ?>
  </ul>
  <?= pager_links($page, count($rows), $limit, array_filter($query)) ?>
</div>
<script src="<?= h(site_asset_url('assets/record-actions.js')) ?>"></script>
<?php
admin_footer();
