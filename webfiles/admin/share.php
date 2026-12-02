<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$link = site_url('join.php?code=' . rawurlencode($mentor['code']));
admin_header('Mentor code & share');
?>
<div class="grid2">
  <div class="card">
    <h2>Mentor code</h2>
    <p class="code-big"><?= h($mentor['code']) ?></p>
    <label>Share link
      <input type="text" readonly value="<?= h($link) ?>" onclick="this.select()">
    </label>
    <button class="btn" type="button" data-copy="<?= h($link) ?>">Copy link</button>
    <p class="muted small">The link opens a page with your branding, the app download button and your code.</p>
    <h3>Message to send students</h3>
    <textarea readonly rows="4" onclick="this.select()">Join <?= h($mentor['app_name']) ?> on MentorApp: install the app, open it and enter code <?= h($mentor['code']) ?>. <?= h($link) ?></textarea>
  </div>
  <div class="card center">
    <h2>QR code</h2>
    <div id="qr" class="qr"></div>
    <p class="muted small">Right-click / long-press to save the image.</p>
  </div>
</div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js"></script>
<script>
  if (window.QRCode) { new QRCode(document.getElementById('qr'), { text: <?= json_encode($link) ?>, width: 220, height: 220 }); }
</script>
<?php
admin_footer();
