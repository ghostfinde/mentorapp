<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

const LICENCE_RETURNED_TO_CREDITS = "EXISTS (SELECT 1 FROM mentor_credit_ledger c
    WHERE c.mentor_id = l.mentor_id AND c.kind = 'licence' AND c.reason = 'licence_return'
      AND SUBSTRING_INDEX(l.note, ' | ', 1) = CONCAT('Licence credit return: ', c.ref))";

$mentor = require_mentor();
$admin = current_admin();
$super = is_super();
$mid = (int) $mentor['id'];
$products = db_all('SELECT id, name, active FROM products WHERE mentor_id = ? ORDER BY name', [$mid]);
$activeProducts = array_values(array_filter($products, static fn(array $product): bool => (int) $product['active'] === 1));

/** Filters shared by the list and the CSV export. */
function licence_filters(int $mid): array
{
    $pf = (int) ($_GET['product'] ?? 0);
    $q = clean_str($_GET['q'] ?? '', 100);
    $ref = clean_str($_GET['ref'] ?? '', 40);
    $un = !empty($_GET['unassigned']);
    $sql = 'SELECT l.*, p.name AS product_name, COALESCE(l.subscription_required, p.requires_subscription) AS needs_subscription,
                   EXISTS(SELECT 1 FROM license_devices d WHERE d.license_id = l.id) devices,
                   ' . LICENCE_RETURNED_TO_CREDITS . ' AS returned_to_credits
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
    fputcsv($out, ['license_key', 'product', 'student_name', 'student_email', 'expires', 'device_limit', 'devices_used', 'status', 'source', 'licence_type', 'purchase_ref', 'bought_on', 'created_at']);
    foreach ($rows as $r) {
        $line = [$r['license_key'], $r['product_name'], $r['user_name'], $r['user_email'], $r['expires_at'], 1, $r['devices'], $r['status'], $r['source'], $r['needs_subscription'] ? 'subscription' : 'one-time', $r['purchase_ref'], $r['purchased_at'], $r['created_at']];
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
    $lic = $id > 0 ? db_one('SELECT l.*, ' . LICENCE_RETURNED_TO_CREDITS . ' AS returned_to_credits
        FROM licenses l WHERE l.id = ? AND l.mentor_id = ?', [$id, $mid]) : null;
    if ($lic && $lic['returned_to_credits'] && in_array($action, ['save', 'restore', 'delete'], true)) {
        flash('error', 'This key was returned to licence credits. Generate a new key to use those credits.');
        redirect('licenses.php?history=1');
    }

    if ($action === 'save' || $action === 'generate') {
        $editing = $action === 'save';
        $back = $editing && $lic ? '?edit=' . $id : '';
        if ($editing && !$lic) {
            flash('error', 'Choose a licence to edit.');
            redirect('licenses.php');
        }
        $pid = post_int('product_id');
        if (!db_val('SELECT id FROM products WHERE id = ? AND mentor_id = ?', [$pid, $mid])) {
            flash('error', 'Choose a product.');
            redirect('licenses.php' . $back);
        }
        $email = strtolower(post_str('user_email', 190));
        if ($email !== '' && !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            flash('error', 'Email is not valid.');
            redirect('licenses.php' . $back);
        }
        $exp = post_str('expires_at', 10);
        if ($exp !== '') {
            $date = DateTimeImmutable::createFromFormat('!Y-m-d', $exp);
            if (!$date || $date->format('Y-m-d') !== $exp) {
                flash('error', 'Enter a valid expiry date or leave it blank.');
                redirect('licenses.php' . $back);
            }
        }
        $owner = [
            'name' => post_str('user_name', 120) ?: null,
            'email' => $email ?: null,
            'user_id' => $email !== '' ? db_val('SELECT id FROM users WHERE email = ?', [$email]) : null,
            'note' => post_str('note', 160) ?: null,
        ];
        if ($editing) {
            db_exec('UPDATE licenses l SET product_id = ?, user_name = ?, user_email = ?, user_id = ?, expires_at = ?, device_limit = 1, note = ?
                WHERE l.id = ? AND l.mentor_id = ? AND NOT ' . LICENCE_RETURNED_TO_CREDITS,
                [$pid, $owner['name'], $owner['email'], $owner['user_id'], $exp ?: null, $owner['note'], $id, $mid]);
            flash('success', 'Licence updated.');
            redirect('licenses.php?history=1');
        }

        $kind = post_str('licence_kind', 20);
        $request = post_str('issue_request', 32);
        if (!in_array($kind, ['normal', 'subscription'], true) || !preg_match('/\A[0-9a-f]{32}\z/', $request)) {
            flash('error', 'Choose a key type and submit the current generation form.');
            redirect('licenses.php');
        }
        $owner['never_expires'] = $exp === '' && post_bool('never_expires');
        $owner['custom_key'] = strtoupper(preg_replace('/[^A-Za-z0-9-]/', '', post_str('license_key', 64)));
        try {
            $issued = licence_issue_one($mentor, $pid, $kind === 'subscription', $exp ?: null, $owner, $request, (int) $admin['id'], $super);
            redirect('licenses.php?generated=' . $issued);
        } catch (DomainException $error) {
            flash('error', $error->getMessage());
        } catch (Throwable $error) {
            error_log('Licence issue failed: ' . $error->getCode());
            flash('error', 'The key could not be generated. Try again.');
        }
        redirect('licenses.php');
    }
    if ($lic && $action === 'revoke') {
        db_exec("UPDATE licenses SET status = 'revoked' WHERE id = ?", [$id]);
        flash('success', 'Licence revoked.');
    }
    if ($lic && $action === 'restore') {
        $restored = db_exec("UPDATE licenses l SET status = 'active' WHERE l.id = ? AND l.mentor_id = ? AND l.status = 'revoked'
            AND NOT " . LICENCE_RETURNED_TO_CREDITS, [$id, $mid]);
        flash($restored ? 'success' : 'error', $restored ? 'Licence restored.' : 'This licence could not be restored.');
    }
    if ($lic && $action === 'reset_devices') {
        flash('error', 'The first device stays linked to this licence. Issue a new key for a different device.');
    }
    if ($lic && $action === 'delete' && $super) {
        $deleted = db_exec("DELETE l FROM licenses l WHERE l.id = ? AND l.mentor_id = ? AND l.status = 'revoked'
            AND NOT EXISTS (SELECT 1 FROM license_devices WHERE license_id = ?) AND NOT " . LICENCE_RETURNED_TO_CREDITS, [$id, $mid, $id]);
        if ($deleted) {
            db_exec('DELETE FROM message_states WHERE viewer_key = ?', ['l' . $id]);
            flash('success', 'Licence deleted.');
        } else {
            flash('error', 'Only revoked licences that have never been activated can be deleted.');
        }
    }
    redirect('licenses.php?history=1');
}

[$limit, $offset, $page] = pager(15);
[$sql, $params, $query] = licence_filters($mid);
$history = isset($_GET['history']) || (bool) array_filter($query);
$rows = $history ? db_all($sql . ' ORDER BY l.id DESC LIMIT ' . $limit . ' OFFSET ' . $offset, $params) : [];
$edit = isset($_GET['edit']) ? db_one('SELECT l.* FROM licenses l WHERE l.id = ? AND l.mentor_id = ? AND NOT ' . LICENCE_RETURNED_TO_CREDITS,
    [(int) $_GET['edit'], $mid]) : null;
$issued = isset($_GET['generated']) ? db_one(
    'SELECT l.id, l.license_key, l.expires_at, COALESCE(l.subscription_required, p.requires_subscription) AS needs_subscription, p.name AS product_name
     FROM licenses l JOIN products p ON p.id = l.product_id WHERE l.id = ? AND l.mentor_id = ? AND l.issue_request IS NOT NULL',
    [(int) $_GET['generated'], $mid]
) : null;
$credits = mentor_credits($mid)['licence'];
$stock = (int) db_val('SELECT COUNT(*) FROM licenses l JOIN products p ON p.id = l.product_id
    WHERE l.mentor_id = ? AND p.active = 1 AND ' . LICENCE_UNASSIGNED_STOCK, [$mid]);
$e = $edit ?: ['id' => 0, 'product_id' => (int) ($query['product'] ?? 0) ?: ($activeProducts[0]['id'] ?? 0),
    'user_name' => '', 'user_email' => '', 'expires_at' => '', 'note' => ''];
$exportQuery = http_build_query(array_filter(array_merge($query, ['export' => 1])));
admin_header('Licence keys', ['assets/records.css']);
?>
<div class="stats licence-summary">
  <div class="stat"><div class="stat-v"><?= $credits ?></div><div class="stat-l">Licence credits available</div></div>
  <?php if ($stock > 0): ?><div class="stat"><div class="stat-v"><?= $stock ?></div><div class="stat-l">Unused purchased keys</div></div><?php endif; ?>
  <a class="btn" href="billing.php?buy=licences">Buy licence credits</a>
  <a class="btn" href="<?= $history ? 'licenses.php' : 'licenses.php?history=1' ?>"><?= $history ? 'Generate a key' : 'Browse issued keys' ?></a>
</div>

<?php if ($issued): ?>
  <section class="card" aria-labelledby="generated-key-title">
    <h2 id="generated-key-title">Licence key ready</h2>
    <p><?= h($issued['product_name']) ?> · <?= $issued['needs_subscription'] ? 'Subscription required' : 'One-time licence' ?></p>
    <p><code><?= h($issued['license_key']) ?></code></p>
    <button class="btn btn-primary" type="button" data-copy="<?= h($issued['license_key']) ?>">Copy key</button>
    <a class="btn" href="licenses.php">Generate another</a>
  </section>
<?php endif; ?>

<?php if (!$edit && !$activeProducts): ?>
  <div class="alert alert-info">Create a <a href="products.php">product</a> first.</div>
<?php elseif ($edit || $super || $credits > 0 || $stock > 0): ?>
<details class="card admin-editor"<?= $edit || (!$history && !$issued) ? ' open' : '' ?>>
  <summary><?= $edit ? 'Edit / assign licence ' . h($edit['license_key']) : 'Generate one key' ?></summary>
  <form method="post" class="admin-editor-body">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="<?= $edit ? 'save' : 'generate' ?>"><input type="hidden" name="id" value="<?= (int) $e['id'] ?>">
    <?php if (!$edit): ?><input type="hidden" name="issue_request" value="<?= h(random_hex(16)) ?>"><?php endif; ?>
    <div class="row3">
      <label>Product <select name="product_id" required><?php foreach ($edit ? $products : $activeProducts as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($e['product_id'], $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select></label>
      <label>Student name <input type="text" name="user_name" maxlength="120" value="<?= h($e['user_name']) ?>"></label>
      <label>Student email <input type="email" name="user_email" maxlength="190" value="<?= h($e['user_email']) ?>"></label>
    </div>
    <div class="row3">
      <label><?= $edit ? 'Expires (empty = never)' : 'Expiry date (optional)' ?> <input type="date" name="expires_at" value="<?= h($e['expires_at']) ?>"></label>
      <label>Note <input type="text" name="note" maxlength="160" value="<?= h($e['note']) ?>"></label>
    </div>
    <?php if (!$edit): ?>
    <div class="row3">
      <label>Licence type
        <select name="licence_kind">
          <option value="normal" selected>Normal · One-time, no app subscription</option>
          <option value="subscription">Subscription · Active app subscription required</option>
        </select>
      </label>
      <label>Custom key (optional) <input type="text" name="license_key" maxlength="64"></label>
      <label class="inline"><input type="checkbox" name="never_expires" value="1"> Never expires</label>
    </div>
    <p class="muted small">A blank expiry uses the product’s default unless you select Never expires.</p>
    <p class="muted small"><?= $super ? 'Super admins can issue keys without spending credits.' : 'Generating one key uses one credit.' ?> Available purchased keys for the same product and type are used first and keep their expiry date. Leave the custom key blank to use this stock.</p>
    <?php endif; ?>
    <button class="btn btn-primary" type="submit"><?= $edit ? 'Save' : 'Generate key' ?></button>
    <?php if ($edit): ?><a class="btn" href="licenses.php?history=1">Cancel</a><?php endif; ?>
  </form>
</details>
<?php else: ?>
  <div class="alert alert-info">You have no licence credits or unused purchased keys. <a href="billing.php?buy=licences">Buy licence credits</a> to generate a key when you need one.</div>
<?php endif; ?>

<p class="muted small">Each key stays linked to the first device it activates on.</p>
<?php if ($history): ?>
<div class="record-results">
  <div class="record-toolbar">
    <details class="card admin-editor record-filter-panel">
      <summary>Filter keys<?= array_filter($query) ? ' (active)' : '' ?></summary>
      <form method="get" class="row admin-editor-body record-filters">
        <input type="hidden" name="history" value="1">
        <select name="product" aria-label="Product"><option value="0">All products</option><?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($query['product'] ?? 0, $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select>
        <input type="text" name="q" value="<?= h($query['q']) ?>" placeholder="Key, email or name" aria-label="Search keys, emails or names">
        <input type="text" name="ref" value="<?= h($query['ref']) ?>" placeholder="Purchase reference" aria-label="Purchase reference">
        <label class="inline"><input type="checkbox" name="unassigned" value="1"<?= $query['unassigned'] ? ' checked' : '' ?>> Unassigned only</label>
        <button class="btn btn-sm" type="submit">Apply filters</button>
        <?php if (array_filter($query)): ?><a class="btn btn-sm" href="licenses.php?history=1">Clear filters</a><?php endif; ?>
      </form>
    </details>
    <a class="btn" href="?<?= h($exportQuery) ?>">Export CSV</a>
  </div>
  <ul class="record-list" role="list" aria-label="Licence keys">
    <?php foreach ($rows as $licence):
        $expired = $licence['expires_at'] && strtotime($licence['expires_at'] . ' 23:59:59') < time();
        $active = $licence['status'] === 'active';
        $assigned = $licence['user_email'] || $licence['user_name'];
        $returnedToCredits = (bool) $licence['returned_to_credits'];
        $status = $returnedToCredits ? 'Returned to credits' : (!$active ? 'Revoked' : ($expired ? 'Expired' : 'Active'));
        $actions = $active ? ['revoke' => 'Revoke'] : ['restore' => 'Restore'];
        if ($super && !$active && !$licence['devices']) {
            $actions['delete'] = 'Delete';
        }
    ?>
      <li class="record-item">
        <div class="record-identity">
          <h2><code><?= h($licence['license_key']) ?></code></h2>
          <div class="record-meta"><?= h($licence['product_name']) ?> · <?= $licence['needs_subscription'] ? 'Subscription' : 'One-time' ?></div>
          <div class="record-status"><span class="badge<?= $active && !$expired ? ' ok' : ' bad' ?>"><?= h($status) ?></span></div>
        </div>

        <?php if (!$returnedToCredits): ?>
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
        <?php endif; ?>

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
  <?= pager_links($page, count($rows), $limit, array_filter($query) + ['history' => 1]) ?>
</div>
<?php endif; ?>
<script src="<?= h(site_asset_url('assets/record-actions.js')) ?>"></script>
<?php
admin_footer();
