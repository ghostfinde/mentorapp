<?php
require_once __DIR__ . '/../includes/site.php';
require_once __DIR__ . '/inc/bootstrap.php';

$reviewPurchase = filter_input(INPUT_GET, 'review_purchase', FILTER_VALIDATE_INT, ['options' => ['min_range' => 1]]);
$afterMentorLogin = $reviewPurchase ? 'pack_orders.php?id=' . $reviewPurchase : 'index.php';
if ($signedInAdmin = current_admin()) {
    redirect($signedInAdmin['role'] === 'mentor' ? $afterMentorLogin : 'index.php');
}
$error = '';
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $email = strtolower(post_str('email', 190));
    $password = (string) post('password', '');
    $okIp = rate_limit_hit('admin_login', 'ip:' . client_ip(), (int) AUTH_LIMIT_PER_15MIN, 900);
    $okEm = rate_limit_hit('admin_login', 'em:' . $email, (int) AUTH_LIMIT_PER_15MIN, 900);
    if (!$okIp || !$okEm) {
        $error = 'Too many attempts. Please wait 15 minutes and try again.';
    } else {
        $a = db_one('SELECT * FROM admins WHERE email = ?', [$email]);
        if ($a && $a['status'] === 'active' && password_verify($password, $a['password_hash'])) {
            if ($a['role'] === 'mentor') {
                $m = find_mentor((int) $a['mentor_id']);
                if (!$m) {
                    $error = 'Your mentor account is not set up. Contact MentorApp support.';
                }
            }
            if ($error === '') {
                if (password_needs_rehash($a['password_hash'], PASSWORD_DEFAULT)) {
                    db_exec('UPDATE admins SET password_hash = ? WHERE id = ?', [password_hash($password, PASSWORD_DEFAULT), $a['id']]);
                }
                admin_login($a);
                redirect($a['role'] === 'superadmin' ? 'super_mentors.php' : $afterMentorLogin);
            }
        } else {
            $error = 'Wrong email or password.';
        }
    }
}
site_header('Mentor Login · MentorApp', '', ['active' => 'login', 'noindex' => true]);
?>
<main class="site-light">
  <div class="container mentor-login">
    <div class="mentor-login-form">
      <h1>Mentor login</h1>
      <p>Sign in to your MentorApp dashboard.</p>
      <?php if ($error): ?><p class="alert alert-error" role="alert"><?= h($error) ?></p><?php endif; ?>
      <form method="post" action="<?= h($reviewPurchase ? 'login.php?review_purchase=' . $reviewPurchase : 'login.php') ?>">
        <?= csrf_field() ?>
        <label for="mentor-email">Email address</label>
        <input id="mentor-email" type="email" name="email" autocomplete="username" maxlength="190" required value="<?= h($_POST['email'] ?? '') ?>">
        <label for="mentor-password">Password</label>
        <div class="mentor-password-field">
          <input id="mentor-password" type="password" name="password" autocomplete="current-password" required>
          <button type="button" class="mentor-password-toggle" aria-controls="mentor-password" data-password-toggle aria-label="Show password" hidden>Show</button>
        </div>
        <button class="btn btn-primary" type="submit">Sign in</button>
      </form>
      <p class="mentor-login-help">Forgot your password? <a href="mailto:<?= h(SUPPORT_EMAIL) ?>?subject=MentorApp%20password%20reset">Contact support</a>.</p>
    </div>
    <div class="mentor-login-intro">
      <?php brand_logo(); ?>
      <h2>Your mentor workspace</h2>
      <p>Manage your academy’s app, programme, and student content in one place.</p>
      <a href="<?= h(site_url('#apply')) ?>">Apply to become a mentor <span aria-hidden="true">→</span></a>
    </div>
  </div>
</main>
<?php
site_footer();
