<?php
/** MT5 trade copier: tokens (create/revoke), status (last heartbeat) and the recent events log. */
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$products = db_all('SELECT id, name, api_code FROM products WHERE mentor_id = ? AND active = 1 ORDER BY name', [$mid]);
$newToken = null;

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'create') {
        $name = post_str('name', 80) ?: 'MT5 terminal';
        $pid = post_int('product_id');
        if ($pid > 0 && !db_val('SELECT id FROM products WHERE id = ? AND mentor_id = ?', [$pid, $mid])) {
            $pid = 0;
        }
        if ((int) db_val("SELECT COUNT(*) FROM copier_tokens WHERE mentor_id = ? AND status = 'active'", [$mid]) >= 10) {
            flash('error', 'You can have at most 10 active copier tokens. Revoke one first.');
            redirect('copier.php');
        }
        $token = copier_token_new();
        db_exec('INSERT INTO copier_tokens (mentor_id, name, token_hash, token_hint, product_id, status, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)',
            [$mid, $name, hash('sha256', $token), substr($token, -6), $pid > 0 ? $pid : null, 'active', now()]);
        $newToken = $token; // shown once below, never stored in plain text
    } elseif ($action === 'revoke') {
        db_exec("UPDATE copier_tokens SET status = 'revoked', revoked_at = ? WHERE id = ? AND mentor_id = ?", [now(), post_int('id'), $mid]);
        flash('success', 'Token revoked. That terminal can no longer publish trades.');
        redirect('copier.php');
    } elseif ($action === 'product') {
        $pid = post_int('product_id');
        if ($pid > 0 && !db_val('SELECT id FROM products WHERE id = ? AND mentor_id = ?', [$pid, $mid])) {
            $pid = 0;
        }
        db_exec('UPDATE copier_tokens SET product_id = ? WHERE id = ? AND mentor_id = ?', [$pid > 0 ? $pid : null, post_int('id'), $mid]);
        flash('success', 'Target channel saved.');
        redirect('copier.php');
    }
}

$tokens = db_all('SELECT t.*, p.name AS product_name FROM copier_tokens t LEFT JOIN products p ON p.id = t.product_id WHERE t.mentor_id = ? ORDER BY t.status, t.id DESC', [$mid]);
$events = db_all('SELECT e.*, t.name AS token_name FROM copier_events e JOIN copier_tokens t ON t.id = e.token_id WHERE e.mentor_id = ? ORDER BY e.id DESC LIMIT 100', [$mid]);
$defaultProduct = $mentor['default_product_id'] ? db_val('SELECT name FROM products WHERE id = ?', [$mentor['default_product_id']]) : null;
admin_header('MT5 trade copier');
?>
<?php if ($newToken): ?>
  <div class="alert alert-success">
    <p><strong>New copier token — copy it now, it is shown only once:</strong></p>
    <div class="row"><input type="text" readonly value="<?= h($newToken) ?>" onclick="this.select()" style="min-width:min(100%,420px)">
      <button class="btn btn-primary" type="button" data-copy="<?= h($newToken) ?>">Copy</button></div>
  </div>
<?php endif; ?>
<div class="grid2">
  <details class="card admin-editor">
    <summary>How the copier works</summary>
    <div class="admin-editor-body">
      <ol class="small">
        <li>Download <a href="<?= h(site_url('mt5/MentorApp_TradeCopier.mq5')) ?>" download>MentorApp_TradeCopier.mq5</a> and copy it to your terminal's <code>MQL5/Experts</code> folder (File → Open Data Folder), then compile it in MetaEditor (F7).</li>
        <li>In MT5: Tools → Options → Expert Advisors → tick <em>Allow WebRequest for listed URL</em> and add <code><?= h(rtrim(SITE_URL, '/')) ?></code>.</li>
        <li>Drag the EA onto any chart, enable <em>Algo Trading</em>, and paste your token into <code>CopierToken</code>.</li>
        <li>Every market position you open is sent to your students' apps as a market BUY/SELL. Pending orders are sent only when they fill. SL/TP changes and closes are recorded here (informational — the app does not close students' trades).</li>
      </ol>
      <p class="muted small">Trades go to the token's channel, else the EA's <code>ProductApiCode</code>, else your default product<?= $defaultProduct ? ' (<strong>' . h($defaultProduct) . '</strong>)' : '' ?>. Positions older than <?= (int) setting_get('copier_stale_minutes', '10') ?> minutes when first seen are recorded but not published.</p>
    </div>
  </details>
  <form method="post" class="card">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="create">
    <h2>Create a token</h2>
    <?php if (!$products): ?><p class="alert alert-info">Create a <a href="products.php">signal product</a> first.</p><?php endif; ?>
    <label>Name (e.g. the terminal / account) <input type="text" name="name" maxlength="80" placeholder="Exness MT5 #1234567"></label>
    <label>Publish to channel
      <select name="product_id"><option value="0">EA setting / default product</option>
        <?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"><?= h($p['name']) ?> (<?= h($p['api_code']) ?>)</option><?php endforeach; ?></select>
    </label>
    <button class="btn btn-primary" type="submit"<?= $products ? '' : ' disabled' ?>>Create token</button>
  </form>
</div>

<div class="card">
  <h2>Tokens</h2>
  <div class="table-wrap"><table>
    <thead><tr><th>Name</th><th>Token</th><th>Channel</th><th>Last heartbeat</th><th>Terminal</th><th>Status</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($tokens as $t):
        $info = json_decode((string) $t['last_info'], true) ?: [];
        $online = $t['last_heartbeat_at'] && strtotime($t['last_heartbeat_at']) > time() - 180; ?>
      <tr>
        <td><?= h($t['name']) ?></td><td><code>mac_…<?= h($t['token_hint']) ?></code></td>
        <td class="small">
          <?php if ($t['status'] === 'active'): ?>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="product"><input type="hidden" name="id" value="<?= (int) $t['id'] ?>">
            <select name="product_id" onchange="this.form.submit()"><option value="0">EA setting / default</option>
              <?php foreach ($products as $p): ?><option value="<?= (int) $p['id'] ?>"<?= selected($t['product_id'], $p['id']) ?>><?= h($p['name']) ?></option><?php endforeach; ?></select></form>
          <?php else: ?><?= h($t['product_name'] ?: '—') ?><?php endif; ?>
        </td>
        <td class="small"><?php if ($t['last_heartbeat_at']): ?><span class="badge <?= $online ? 'ok' : 'bad' ?>"><?= $online ? 'online' : 'offline' ?></span> <?= h($t['last_heartbeat_at']) ?><?php else: ?><span class="muted">never</span><?php endif; ?></td>
        <td class="small"><?= h(trim(($info['account'] ?? '') . ' ' . ($info['server'] ?? ''))) ?>
          <?php if (isset($info['positions'])): ?><div class="muted"><?= (int) $info['positions'] ?> positions · <?= (int) ($info['pending'] ?? 0) ?> pending · queue <?= (int) ($info['queued'] ?? 0) ?> · EA <?= h($info['ea_version'] ?? '') ?></div><?php endif; ?></td>
        <td><span class="badge <?= $t['status'] === 'active' ? 'ok' : 'bad' ?>"><?= h($t['status']) ?></span></td>
        <td><?php if ($t['status'] === 'active'): ?><form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="revoke"><input type="hidden" name="id" value="<?= (int) $t['id'] ?>">
          <button class="btn btn-sm btn-danger" data-confirm="Revoke this token? The terminal stops publishing immediately.">Revoke</button></form><?php endif; ?></td>
      </tr>
    <?php endforeach; if (!$tokens): ?><tr><td colspan="7" class="muted">No tokens yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>

<div class="card">
  <h2>Recent copier events</h2>
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Terminal</th><th>Event</th><th>Ticket</th><th>Symbol</th><th>Type</th><th>Vol</th><th>Price</th><th>SL / TP</th><th>Result</th></tr></thead>
    <tbody>
    <?php foreach ($events as $ev): ?>
      <tr>
        <td class="small nowrap"><?= h($ev['created_at']) ?></td><td class="small"><?= h($ev['token_name']) ?></td><td><?= h($ev['event']) ?></td>
        <td class="small"><?= h($ev['ticket']) ?></td><td><?= h($ev['symbol']) ?></td><td class="small"><?= h($ev['type']) ?></td><td class="small"><?= h($ev['volume']) ?></td>
        <td class="small"><?= h($ev['price'] !== null ? rtrim(rtrim($ev['price'], '0'), '.') : '') ?></td>
        <td class="small"><?= h(($ev['sl'] !== null ? rtrim(rtrim($ev['sl'], '0'), '.') : '—') . ' / ' . ($ev['tp'] !== null ? rtrim(rtrim($ev['tp'], '0'), '.') : '—')) ?></td>
        <td class="small"><span class="badge <?= in_array($ev['result'], ['published', 'filled', 'updated', 'closed', 'pending', 'cancelled'], true) ? 'ok' : ($ev['result'] === 'duplicate' ? '' : 'bad') ?>"><?= h($ev['result']) ?></span>
          <div class="muted"><?= h($ev['message']) ?></div></td>
      </tr>
    <?php endforeach; if (!$events): ?><tr><td colspan="10" class="muted">No events yet. Attach the EA and open a trade.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
</div>
<?php
admin_footer();
