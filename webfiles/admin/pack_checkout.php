<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';
require_once __DIR__ . '/../api/lib/student_commerce.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$ready = student_commerce_installed();
$config = $ready ? scan_checkout_config($mid) : ['methods' => [], 'terms' => ''];
$form = $config['draft'] ?? null;
if ($form === null) {
    $form = $config['methods'];
    if (isset($form['bank'])) {
        $form['bank'] += $form['bank']['details'];
    }
    foreach ($form as &$method) {
        $method['enabled'] = true;
    }
    unset($method);
}
$terms = $config['terms'];
$error = '';

if ($ready && $_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $form = scan_checkout_input(is_array($_POST['method'] ?? null) ? $_POST['method'] : []);
    $terms = post_str('terms', 12000);
    try {
        $methods = scan_checkout_methods($form);
        db_exec('INSERT INTO mentor_scan_checkout (mentor_id, methods, terms, updated_at) VALUES (?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE methods = VALUES(methods), terms = VALUES(terms), updated_at = VALUES(updated_at)',
            [$mid, json_encode(['published' => $methods, 'draft' => $form], JSON_THROW_ON_ERROR), $terms, now()]);
        flash('success', 'Student checkout settings saved.');
        redirect('pack_checkout.php');
    } catch (DomainException $problem) {
        $error = $problem->getMessage();
    }
}
admin_header('Student payment methods', ['assets/student-commerce.css']);
function checkout_field(array $form, string $method, string $field): string
{
    $value = is_array($form[$method] ?? null) ? ($form[$method][$field] ?? '') : '';
    return h(is_scalar($value) ? $value : '');
}
?>
<div class="commerce-links commerce-store-links"><a href="pack_orders.php">&larr; Mentor billing</a><a href="settings.php#support">Quick reply links</a></div>
<?php if (!$ready): ?>
  <p class="alert alert-info">Apply database upgrade 006 to enable student checkout.</p>
<?php else: ?>
<p class="muted">Set up your payment details once. Students use the same methods and terms when buying scan packs or one-time licences.</p>
<?php if ($error !== ''): ?><p class="alert alert-error" role="alert"><?= h($error) ?></p><?php endif; ?>
<form method="post">
  <?= csrf_field() ?>
  <div class="grid2">
    <fieldset class="card checkout-method">
      <legend>Bank transfer (ZAR)</legend>
      <label class="inline"><input type="checkbox" name="method[bank][enabled]" value="1"<?= checked(!empty($form['bank']['enabled'])) ?>> Offer bank transfer</label>
      <div class="checkout-fields">
      <?php foreach (array_diff_key(MENTOR_EFT_FIELDS, ['whatsapp' => true]) as $field => $label): ?>
        <label><?= h($label) ?><input type="text" name="method[bank][<?= h($field) ?>]" maxlength="120" value="<?= checkout_field($form, 'bank', $field) ?>"></label>
      <?php endforeach; ?>
      </div>
    </fieldset>
    <fieldset class="card checkout-method">
      <legend>PayShap (ZAR)</legend>
      <label class="inline"><input type="checkbox" name="method[payshap][enabled]" value="1"<?= checked(!empty($form['payshap']['enabled'])) ?>> Offer PayShap</label>
      <label>Registered cellphone number or ShapID
        <input type="text" name="method[payshap][shap_id]" maxlength="80" placeholder="0821234567@bank" autocapitalize="none" spellcheck="false" value="<?= checkout_field($form, 'payshap', 'shap_id') ?>">
      </label>
      <label>Bank name
        <input type="text" name="method[payshap][bank_name]" maxlength="120" placeholder="Bank linked to your ShapID" value="<?= checkout_field($form, 'payshap', 'bank_name') ?>">
      </label>
      <label>Recipient name (optional)
        <input type="text" name="method[payshap][recipient]" maxlength="120" placeholder="Name shown in the banking app" value="<?= checkout_field($form, 'payshap', 'recipient') ?>">
      </label>
      <label>Extra payment instructions (optional)
        <textarea name="method[payshap][instructions]" rows="2" maxlength="2000"><?= checkout_field($form, 'payshap', 'instructions') ?></textarea>
      </label>
    </fieldset>
    <fieldset class="card checkout-method">
      <legend>USDT</legend>
      <label class="inline"><input type="checkbox" name="method[usdt][enabled]" value="1"<?= checked(!empty($form['usdt']['enabled'])) ?>> Offer USDT</label>
      <label>Network<input type="text" name="method[usdt][network]" maxlength="60" placeholder="TRON (TRC20)" value="<?= checkout_field($form, 'usdt', 'network') ?>"></label>
      <label>Wallet address<input type="text" name="method[usdt][wallet]" maxlength="128" value="<?= checkout_field($form, 'usdt', 'wallet') ?>" spellcheck="false"></label>
      <label>USDT per R1<input type="number" name="method[usdt][rate]" min="0.000001" max="100" step="0.000001" value="<?= checkout_field($form, 'usdt', 'rate') ?>"></label>
      <p class="muted small">Your rate sets the amount shown to the student at checkout.</p>
    </fieldset>
    <fieldset class="card checkout-method">
      <legend>Payment link (ZAR)</legend>
      <label class="inline"><input type="checkbox" name="method[link][enabled]" value="1"<?= checked(!empty($form['link']['enabled'])) ?>> Offer a payment link</label>
      <label>Secure checkout link<input type="url" name="method[link][url]" maxlength="500" placeholder="https://" value="<?= checkout_field($form, 'link', 'url') ?>"></label>
      <label>Instructions<textarea name="method[link][instructions]" rows="3" maxlength="2000"><?= checkout_field($form, 'link', 'instructions') ?></textarea></label>
    </fieldset>
    <fieldset class="card checkout-method">
      <legend>Other payment method (ZAR)</legend>
      <label class="inline"><input type="checkbox" name="method[other][enabled]" value="1"<?= checked(!empty($form['other']['enabled'])) ?>> Offer another method</label>
      <label>Payment method name<input type="text" name="method[other][label]" maxlength="50" value="<?= checkout_field($form, 'other', 'label') ?>"></label>
      <label>Instructions<textarea name="method[other][instructions]" rows="3" maxlength="2000"><?= checkout_field($form, 'other', 'instructions') ?></textarea></label>
    </fieldset>
  </div>
  <h2>International payments (USD)</h2>
  <p class="muted">Enable a method that can receive US dollars. When you set a USD base price, South African clients can pay the converted rand amount using one of your ZAR methods.</p>
  <div class="grid2">
    <fieldset class="card checkout-method">
      <legend>USD payment link</legend>
      <label class="inline"><input type="checkbox" name="method[link_usd][enabled]" value="1"<?= checked(!empty($form['link_usd']['enabled'])) ?>> Offer a USD payment link</label>
      <label>USD checkout link<input type="url" name="method[link_usd][url]" maxlength="500" placeholder="https://" value="<?= checkout_field($form, 'link_usd', 'url') ?>"></label>
      <p class="muted small">Use a link where clients can enter the USD amount shown on their order.</p>
      <label>Instructions<textarea name="method[link_usd][instructions]" rows="3" maxlength="2000"><?= checkout_field($form, 'link_usd', 'instructions') ?></textarea></label>
    </fieldset>
    <fieldset class="card checkout-method">
      <legend>Other USD payment method</legend>
      <label class="inline"><input type="checkbox" name="method[other_usd][enabled]" value="1"<?= checked(!empty($form['other_usd']['enabled'])) ?>> Offer another USD method</label>
      <label>Payment method name<input type="text" name="method[other_usd][label]" maxlength="50" value="<?= checkout_field($form, 'other_usd', 'label') ?>"></label>
      <label>USD payment instructions<textarea name="method[other_usd][instructions]" rows="3" maxlength="2000" placeholder="For example, include the details for an international bank transfer."><?= checkout_field($form, 'other_usd', 'instructions') ?></textarea></label>
    </fieldset>
  </div>
  <div class="card">
    <h2>Payment terms and conditions</h2>
    <label for="payment-terms">What should students know before paying?</label>
    <textarea id="payment-terms" name="terms" rows="5" maxlength="12000" placeholder="Describe payment confirmation, refunds and how to get help."><?= h($terms) ?></textarea>
    <button class="btn btn-primary" type="submit">Save payment settings</button>
  </div>
</form>
<?php endif; ?>
<?php admin_footer(); ?>
