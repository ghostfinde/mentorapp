<?php
require_once __DIR__ . '/includes/site.php';
site_session();

$sent = false;
$error = '';
$old = ['name' => '', 'email' => '', 'phone' => '', 'business_name' => '', 'students' => '', 'message' => ''];
if (($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'POST') {
    foreach ($old as $k => $_) {
        $old[$k] = clean_str($_POST[$k] ?? '', $k === 'message' ? 3000 : 190);
    }
    $token = (string) ($_POST['csrf'] ?? '');
    if (!hash_equals($_SESSION['pub_csrf'], $token)) {
        $error = 'Your session expired. Please submit the form again.';
    } elseif (!empty($_POST['website'])) {
        $sent = true; // honeypot: pretend success for bots
    } elseif ($old['name'] === '' || !filter_var($old['email'], FILTER_VALIDATE_EMAIL)) {
        $error = 'Please enter your name and a valid email address.';
    } elseif (empty($_POST['consent'])) {
        $error = 'Please agree to be contacted about your application.';
    } elseif (!rate_limit_hit('apply', 'ip:' . client_ip(), 5, 3600)) {
        $error = 'Too many applications from your connection. Please try again later.';
    } else {
        db_exec(
            'INSERT INTO mentor_applications (name, email, phone, business_name, students, message, status, ip, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)',
            [$old['name'], strtolower($old['email']), substr($old['phone'], 0, 30) ?: null, substr($old['business_name'], 0, 120) ?: null, substr($old['students'], 0, 40) ?: null, $old['message'] ?: null, 'new', client_ip(), now()]
        );
        $to = setting_get('contact_email', SUPPORT_EMAIL);
        if ($to !== '' && filter_var($to, FILTER_VALIDATE_EMAIL)) {
            @mail($to, 'New MentorApp mentor application', "Name: {$old['name']}\nEmail: {$old['email']}\nPhone: {$old['phone']}\nBusiness: {$old['business_name']}\nStudents: {$old['students']}\n\n{$old['message']}", 'From: ' . MAIL_FROM);
        }
        $sent = true;
    }
}
$download = download_url();
site_header('MentorApp — your own branded trading app', 'A white-label Android app for forex mentors: AI chart scanner on your own Gemini key, AI bot, signals, lessons and a scan store, all under your brand.');
?>
<section class="hero">
  <div class="container hero-grid">
    <div>
      <p class="eyebrow">For forex &amp; trading mentors</p>
      <h1>Your academy, in your students' pocket — under <span class="grad">your brand</span>.</h1>
      <p class="lead">MentorApp gives every mentor a branded Android app: AI chart scanner, AI-Algo bot, live signals, lessons, news and a built-in store. Your students install one app and type your code — it instantly becomes yours.</p>
      <div class="cta">
        <a class="btn btn-primary btn-lg" href="#apply">Become a mentor</a>
        <a class="btn btn-lg" href="<?= e($download) ?>" rel="noopener">Download the app</a>
      </div>
    </div>
    <div class="hero-phone">
      <div class="phone">
        <div class="phone-head"><div class="phone-logo ph"></div><div><div class="phone-name">Your Academy</div><div class="phone-tag">Learn. Scan. Trade.</div></div></div>
        <div class="phone-card"><div class="phone-title">AI Chart Scanner</div><div class="phone-sub">BULLISH · 72% · Entry 1.0850</div></div>
        <div class="phone-card"><div class="phone-title">Signals</div><div class="phone-sub">BUY XAUUSD @ 2650.50</div></div>
        <div class="phone-card"><div class="phone-title">Lessons</div><div class="phone-sub">Price action 101</div></div>
        <div class="phone-btn">Scan chart</div>
      </div>
    </div>
  </div>
</section>

<section id="features" class="section">
  <div class="container">
    <h2>Everything your students need, one app</h2>
    <div class="features">
      <div class="feature"><h3>Branded app</h3><p>Your name, logo, splash screen, colours and one of five skins. Change it from your dashboard and every student's app updates.</p></div>
      <div class="feature"><h3>AI chart scanner</h3><p>Students snap a chart and get trend, entry, stop loss and take profit using your strategy prompts — on your own Google Gemini key, so you control cost and quality.</p></div>
      <div class="feature"><h3>AI-Algo bot</h3><p>An automated scanner that watches charts on the student's phone and explains setups in plain language.</p></div>
      <div class="feature"><h3>Signals</h3><p>Post a BUY or SELL with SL/TP from the dashboard; licence holders get it in seconds.</p></div>
      <div class="feature"><h3>Lessons &amp; AI tutor</h3><p>Built-in trading lessons with an AI tutor that answers questions in context.</p></div>
      <div class="feature"><h3>Scan store</h3><p>Sell scan packs and subscriptions via PayFast in rand, give free scans, and hand out redeem codes at webinars.</p></div>
    </div>
  </div>
</section>

<section id="how" class="section alt">
  <div class="container">
    <h2>How it works</h2>
    <ol class="steps">
      <li><strong>Apply.</strong> We set up your mentor code and dashboard.</li>
      <li><strong>Brand it.</strong> Upload your logo, pick a skin, connect your Gemini key, set your prices.</li>
      <li><strong>Share your code.</strong> Students install MentorApp and enter your code (or scan your QR).</li>
      <li><strong>Grow.</strong> Post signals, messages and news; track scans, students and sales.</li>
    </ol>
  </div>
</section>

<section id="pricing" class="section">
  <div class="container">
    <h2>Pricing</h2>
    <div class="card pricing">
      <p><?= nl2br(e(setting_get('pricing_text', 'Pricing is tailored to the size of your community. Apply below and we will send you a quote.'))) ?></p>
      <a class="btn btn-primary" href="#apply">Get a quote</a>
    </div>
  </div>
</section>

<section id="apply" class="section alt">
  <div class="container narrow">
    <h2>Become a mentor</h2>
    <?php if ($sent): ?>
      <div class="alert alert-success">Thanks! We received your application and will contact you soon.</div>
    <?php else: ?>
      <?php if ($error): ?><div class="alert alert-error"><?= e($error) ?></div><?php endif; ?>
      <form method="post" action="#apply" class="card">
        <input type="hidden" name="csrf" value="<?= e($_SESSION['pub_csrf']) ?>">
        <div class="hp"><label>Website <input type="text" name="website" tabindex="-1" autocomplete="off"></label></div>
        <div class="row3">
          <label>Your name <input type="text" name="name" required maxlength="120" value="<?= e($old['name']) ?>"></label>
          <label>Email <input type="email" name="email" required maxlength="190" value="<?= e($old['email']) ?>"></label>
          <label>Phone / WhatsApp <input type="tel" name="phone" maxlength="30" value="<?= e($old['phone']) ?>"></label>
        </div>
        <div class="row3">
          <label>Academy / brand name <input type="text" name="business_name" maxlength="120" value="<?= e($old['business_name']) ?>"></label>
          <label>Number of students
            <select name="students"><?php foreach (['', '1-50', '51-200', '201-1000', '1000+'] as $o): ?><option<?= $old['students'] === $o ? ' selected' : '' ?>><?= e($o) ?></option><?php endforeach; ?></select>
          </label>
        </div>
        <label>Tell us about your academy <textarea name="message" rows="4" maxlength="3000"><?= e($old['message']) ?></textarea></label>
        <label class="inline"><input type="checkbox" name="consent" value="1" required> I agree that MentorApp may contact me about this application (see the <a href="privacy.php">privacy policy</a>).</label>
        <button class="btn btn-primary" type="submit">Send application</button>
      </form>
    <?php endif; ?>
  </div>
</section>
<?php
site_footer();
