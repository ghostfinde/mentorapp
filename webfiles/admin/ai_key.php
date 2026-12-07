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
admin_header('Gemini AI key', ['assets/ai-key.css']);
$hasKey = !empty($mentor['gemini_key_enc']);
?>
<div class="gemini-settings">
  <div class="gemini-status">
    <div class="gemini-key-state">
      <span class="gemini-badge<?= $hasKey ? ' is-saved' : '' ?>"><?= $hasKey ? 'Key saved' : 'No key saved' ?></span>
      <?php if ($hasKey): ?><code class="muted" title="Last four characters of your saved key">…<?= h($mentor['gemini_key_hint']) ?></code><?php endif; ?>
    </div>
    <?php if ($hasKey): ?>
      <form method="post">
        <?= csrf_field() ?>
        <input type="hidden" name="action" value="remove">
        <button class="gemini-remove" type="submit" data-confirm="Remove your Gemini key? The scanner and tutor will stop working until you add a key.">Remove key</button>
      </form>
    <?php endif; ?>
  </div>

  <form method="post" id="gemini-key-form" class="gemini-fields" autocomplete="off">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save">
    <label for="gemini-api-key">Gemini API key
      <input id="gemini-api-key" type="password" name="gemini_key" placeholder="<?= $hasKey ? 'Paste a replacement key' : 'Paste your API key' ?>" autocomplete="new-password" spellcheck="false" autocapitalize="none" aria-describedby="gemini-key-help">
      <span id="gemini-key-help" class="gemini-help"><?= $hasKey ? 'Leave blank to keep your saved key.' : 'Your key is stored encrypted.' ?></span>
    </label>
    <label for="gemini-model">Model
      <select id="gemini-model" name="gemini_model">
        <?php foreach ($models as $v => $label): ?><option value="<?= h($v) ?>"<?= selected($mentor['gemini_model'] ?? '', $v) ?>><?= h($label) ?></option><?php endforeach; ?>
      </select>
    </label>
  </form>

  <div class="gemini-actions">
    <button class="btn btn-primary" type="submit" form="gemini-key-form">Save settings</button>
    <form method="post">
      <?= csrf_field() ?>
      <input type="hidden" name="action" value="test">
      <button class="btn" type="submit" aria-describedby="gemini-test-help"<?= $hasKey ? '' : ' disabled' ?>>Test key</button>
    </form>
    <p id="gemini-test-help" class="gemini-help"><?= $hasKey ? 'Uses the saved key for one test request.' : 'Save a key to run a test.' ?></p>
  </div>

  <div class="gemini-guides">
    <details>
      <summary>How to get a key</summary>
      <ol class="gemini-help">
        <li>Open <a href="https://aistudio.google.com/apikey" target="_blank" rel="noopener">API keys in Google AI Studio</a>.</li>
        <li>Create an API key. For higher limits, set up billing on its Google Cloud project.</li>
        <li>Paste the key here, save it and select Test key.</li>
      </ol>
    </details>
    <details>
      <summary>AI usage and billing</summary>
      <p class="gemini-help">Scans, tutor answers and AI explanations use the Google project linked to your key. Students are charged a scan only when Gemini returns a valid analysis.</p>
    </details>
  </div>
</div>
<?php
admin_footer();
