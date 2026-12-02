<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

if (current_admin()) {
    redirect('index.php');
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
                redirect($a['role'] === 'superadmin' ? 'super_mentors.php' : 'index.php');
            }
        } else {
            $error = 'Wrong email or password.';
        }
    }
}
admin_header('Sign in');
?>
<div class="card narrow">
  <?php if ($error): ?><div class="alert alert-error"><?= h($error) ?></div><?php endif; ?>
  <form method="post" autocomplete="on">
    <?= csrf_field() ?>
    <label>Email <input type="email" name="email" required autofocus value="<?= h($_POST['email'] ?? '') ?>"></label>
    <label>Password <input type="password" name="password" required></label>
    <button class="btn btn-primary" type="submit">Sign in</button>
  </form>
  <p class="muted small">Forgot your password? Email <a href="mailto:<?= h(SUPPORT_EMAIL) ?>"><?= h(SUPPORT_EMAIL) ?></a> and we will reset it.</p>
</div>
<?php
admin_footer();
