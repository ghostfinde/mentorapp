<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$admin = require_login();
$ownMentor = $admin['role'] === 'mentor' ? find_mentor((int) $admin['mentor_id']) : null;

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = post_str('action', 20);
    $current = (string) post('current', '');

    if ($action === 'password') {
        $new = (string) post('new', '');
        $confirm = (string) post('confirm', '');
        if (!password_verify($current, $admin['password_hash'])) {
            flash('error', 'Your current password is wrong.');
        } elseif (strlen($new) < 10) {
            flash('error', 'Use at least 10 characters for the new password.');
        } elseif ($new !== $confirm) {
            flash('error', 'The new passwords do not match.');
        } elseif (password_verify($new, $admin['password_hash'])) {
            flash('error', 'Choose a password different from the current one.');
        } else {
            db_exec('UPDATE admins SET password_hash = ?, must_change_password = 0 WHERE id = ?', [password_hash($new, PASSWORD_DEFAULT), $admin['id']]);
            session_regenerate_id(true);
            flash('success', 'Password changed.');
            redirect($admin['role'] === 'superadmin' ? 'super_mentors.php' : 'index.php');
        }
        redirect('account.php');
    }

    if ($action === 'profile' && (int) $admin['must_change_password'] !== 1) {
        $name = post_str('name', 120);
        $email = strtolower(post_str('email', 190));
        if ($name === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            flash('error', 'Enter your name and a valid email address.');
            redirect('account.php');
        }
        if ($email !== $admin['email']) {
            if (!password_verify($current, $admin['password_hash'])) {
                flash('error', 'Enter your current password to change your login email.');
                redirect('account.php');
            }
            if (db_val('SELECT id FROM admins WHERE email = ? AND id <> ?', [$email, $admin['id']])) {
                flash('error', 'That email is already used by another dashboard login.');
                redirect('account.php');
            }
        }
        db_exec('UPDATE admins SET name = ?, email = ? WHERE id = ?', [$name, $email, $admin['id']]);
        if ($ownMentor) {
            db_exec('UPDATE mentors SET contact_name = ?, contact_email = ?, updated_at = ? WHERE id = ?', [$name, $email, now(), $ownMentor['id']]);
        }
        flash('success', 'Profile saved.');
        redirect('account.php');
    }
}
admin_header('Profile & password');
?>
<?php if ((int) $admin['must_change_password'] === 1): ?>
  <p class="alert alert-info">You are using a temporary password. Choose your own to continue.</p>
<?php endif; ?>
<div class="grid2">
  <?php if ((int) $admin['must_change_password'] !== 1): ?>
  <form method="post" class="card">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="profile">
    <h2>Profile</h2>
    <label>Your name <input type="text" name="name" maxlength="120" required value="<?= h($admin['name']) ?>"></label>
    <label>Login email (also where MentorApp contacts you) <input type="email" name="email" maxlength="190" required value="<?= h($admin['email']) ?>"></label>
    <label>Current password (only needed to change the email) <input type="password" name="current" autocomplete="current-password"></label>
    <?php if ($ownMentor): ?>
      <dl class="dl small">
        <dt>Mentor code</dt><dd><code><?= h($ownMentor['code']) ?></code> (fixed — ask <?= h(SUPPORT_EMAIL) ?> to change it)</dd>
        <dt>App name</dt><dd><?= h($ownMentor['app_name']) ?> · <a href="branding.php">edit branding</a></dd>
        <dt>Student support</dt><dd><?= h($ownMentor['support_email'] ?: SUPPORT_EMAIL) ?> · <a href="settings.php">edit</a></dd>
      </dl>
    <?php endif; ?>
    <button class="btn btn-primary" type="submit">Save profile</button>
  </form>
  <?php endif; ?>
  <form method="post" class="card">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="password">
    <h2>Change password</h2>
    <label>Current password <input type="password" name="current" required autocomplete="current-password"></label>
    <label>New password (min 10 characters) <input type="password" name="new" required minlength="10" autocomplete="new-password"></label>
    <label>Confirm new password <input type="password" name="confirm" required minlength="10" autocomplete="new-password"></label>
    <button class="btn btn-primary" type="submit">Save password</button>
  </form>
</div>
<?php
admin_footer();
