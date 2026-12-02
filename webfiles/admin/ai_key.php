<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$models = ['' => 'Default (' . GEMINI_MODEL . ')', 'gemini-2.5-flash-lite' => 'gemini-2.5-flash-lite', 'gemini-flash-lite-latest' => 'gemini-flash-lite-latest', 'gemini-2.5-flash' => 'gemini-2.5-flash (slower, more expensive)'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    if ($action === 'save') {
        $key = trim((string) post('gemini_key', ''));
        $model = post_str('gemini_model', 60);
        if (!array_key_exists($model, $models)) {
            $model = '';
        }
        if ($key !== '') {
            if (!preg_match('/^[A-Za-z0-9_-]{20,100}$/', $key)) {
                flash('error', 'That does not look like a Gemini API key (it usually starts with "AIza").');
                redirect('ai_key.php');
            }
            try {
                $enc = encrypt_secret($key);
            } catch (Throwable $e) {
                flash('error', 'Could not encrypt the key: ' . $e->getMessage());
                redirect('ai_key.php');
            }
            db_exec('UPDATE mentors SET gemini_key_enc = ?, gemini_key_hint = ?, gemini_model = ?, updated_at = ? WHERE id = ?',
                [$enc, substr($key, -4), $model !== '' ? $model : null, now(), $mid]);
            flash('success', 'Gemini key saved (encrypted). Use "Test key" to check it.');
        } else {
            db_exec('UPDATE mentors SET gemini_model = ? WHERE id = ?', [$model !== '' ? $model : null, $mid]);
            flash('success', 'Model saved.');
        }
        redirect('ai_key.php');
    }
    if ($action === 'remove') {
        db_exec('UPDATE mentors SET gemini_key_enc = NULL, gemini_key_hint = NULL WHERE id = ?', [$mid]);
        flash('success', 'Gemini key removed. The scanner and tutor stop working until you add a key.');
        redirect('ai_key.php');
    }
    if ($action === 'test') {
        if (!rate_limit_hit('keytest', 'm' . $mid, 20, 3600)) {
            flash('error', 'Too many tests this hour.');
            redirect('ai_key.php');
        }
        $fresh = find_mentor($mid);
        $res = gemini_generate($fresh, ['parts' => [['text' => 'Reply with the single word OK.']], 'max_tokens' => 10, 'temperature' => 0]);
        if ($res['ok']) {
            flash('success', 'The key works. Model ' . $res['model'] . ' answered: "' . substr(trim($res['text']), 0, 40) . '"');
        } elseif ($res['code'] === 'AI_TRUNCATED') {
            flash('success', 'The key works (model ' . $res['model'] . ' answered).');
        } else {
            $why = ['MENTOR_KEY_INVALID' => 'The key is missing, invalid or not allowed to use the Gemini API.', 'MENTOR_KEY_LIMIT' => 'The key works but has hit its quota / rate limit right now.'];
            flash('error', 'Test failed: ' . ($why[$res['code']] ?? $res['message']) . (isset($res['detail']) ? ' (' . $res['detail'] . ')' : '') . ' [HTTP ' . (int) ($res['status'] ?? 0) . ']');
        }
        redirect('ai_key.php');
    }
}
admin_header('Gemini AI key');
?>
<div class="grid2">
<form method="post" class="card" autocomplete="off">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save">
  <p>Status:
    <?php if ($mentor['gemini_key_enc']): ?><span class="badge ok">Connected</span> key ending in <code>…<?= h($mentor['gemini_key_hint']) ?></code>
    <?php else: ?><span class="badge bad">Not connected</span><?php endif; ?>
  </p>
  <label>Gemini API key (write-only: it is stored encrypted and never shown again)
    <input type="password" name="gemini_key" placeholder="<?= $mentor['gemini_key_enc'] ? 'Leave empty to keep the current key' : 'AIza...' ?>" autocomplete="new-password">
  </label>
  <label>Model
    <select name="gemini_model">
      <?php foreach ($models as $v => $label): ?><option value="<?= h($v) ?>"<?= selected($mentor['gemini_model'] ?? '', $v) ?>><?= h($label) ?></option><?php endforeach; ?>
    </select>
  </label>
  <button class="btn btn-primary" type="submit">Save</button>
</form>
<div class="card">
  <h2>Test</h2>
  <p class="muted small">Makes one tiny request with your key (costs a fraction of a cent).</p>
  <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="test"><button class="btn" type="submit"<?= $mentor['gemini_key_enc'] ? '' : ' disabled' ?>>Test key</button></form>
  <?php if ($mentor['gemini_key_enc']): ?>
  <form method="post" class="mt"><?= csrf_field() ?><input type="hidden" name="action" value="remove"><button class="btn btn-danger" type="submit" data-confirm="Remove your Gemini key? The scanner will stop working.">Remove key</button></form>
  <?php endif; ?>
  <h3>How to get a key</h3>
  <ol class="small">
    <li>Open <a href="https://aistudio.google.com/apikey" target="_blank" rel="noopener">Google AI Studio &rarr; API keys</a> with your Google account.</li>
    <li>Create an API key (enable billing on the Google Cloud project for higher limits).</li>
    <li>Paste it here and press Save, then Test key.</li>
  </ol>
  <p class="muted small">Every scan, tutor answer and AI explanation your students use is billed to this key. Students are only charged a scan when the AI returns a valid analysis.</p>
</div>
</div>
<?php
admin_footer();
