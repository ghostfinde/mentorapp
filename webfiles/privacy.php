<?php
require_once __DIR__ . '/includes/site.php';
$contact = setting_get('contact_email', SUPPORT_EMAIL);
site_header('Privacy policy · MentorApp', 'How MentorApp collects, uses and protects personal information (POPIA).');
?>
<main class="section">
<div class="container narrow prose">
<h1>Privacy policy</h1>
<p class="muted">Last updated: <?= e(date('j F Y', filemtime(__FILE__))) ?></p>

<p>This policy explains how MentorApp ("we", "us") processes personal information when you use the MentorApp mobile app, our website at mentorapp.co.za and the mentor dashboard. We process personal information in line with the Protection of Personal Information Act 4 of 2013 ("POPIA").</p>

<h2>1. Who is responsible</h2>
<p>MentorApp provides the platform. Each trading mentor or academy whose code you enter ("your mentor") uses MentorApp to run their branded app. For information that is only used to provide the platform (for example security logs and payment records), MentorApp is the responsible party. Your mentor can see the information described in section 4 for their own students and is responsible for how they use it (for example, messages they send you). Contact: <a href="mailto:<?= e($contact) ?>"><?= e($contact) ?></a>.</p>

<h2>2. What we collect</h2>
<ul>
  <li><strong>Device identifier:</strong> a random ID created by the app when it is installed. It is not your phone's IMEI or advertising ID. We use it to keep your scan balance and settings per mentor.</li>
  <li><strong>Mentor code</strong> you entered and app version.</li>
  <li><strong>Account details</strong> (only if you register): name, email address and a securely hashed password.</li>
  <li><strong>Usage records:</strong> scans you run (strategy, symbol, timeframe, time, success or error), scan balance changes, redeemed codes, messages read or deleted, and licence activations.</li>
  <li><strong>Chart images</strong> you submit for AI analysis. They are sent to the AI provider to produce the analysis and are <em>not stored</em> on our servers.</li>
  <li><strong>Questions</strong> you ask the AI tutor and analysis data you ask the app to explain. These are sent to the AI provider to generate an answer and are not stored by us beyond rate-limit counters.</li>
  <li><strong>Payments:</strong> the item you bought, amount, status and the PayFast payment reference. Card and bank details are entered on PayFast's secure page and are <em>never</em> received or stored by us.</li>
  <li><strong>Community</strong> (optional): username, display name, posts, likes, follows and comments you create.</li>
  <li><strong>Technical logs:</strong> IP address and timestamps, used for security and abuse prevention (for example rate limiting).</li>
  <li><strong>Mentor applications</strong> submitted on our website: name, contact details and the information you provide.</li>
</ul>

<h2>3. Why we use it (purpose and lawful basis)</h2>
<ul>
  <li>To provide the app and the services you request, including keeping your balance and purchases (performance of a contract).</li>
  <li>To process payments and prevent fraud (contract and legitimate interest).</li>
  <li>To keep the service secure, prevent abuse and enforce limits (legitimate interest).</li>
  <li>To let your mentor support you and send you messages inside the app (contract / legitimate interest).</li>
  <li>To comply with legal obligations such as tax and accounting record-keeping.</li>
</ul>
<p>We do not sell personal information and we do not use it for third-party advertising.</p>

<h2>4. Who we share it with</h2>
<ul>
  <li><strong>Your mentor:</strong> your scan balance and usage, purchases, subscription status, account email (if registered) and licence information for their app.</li>
  <li><strong>Google (Gemini API):</strong> chart images, tutor questions and analysis text are sent to Google to generate AI answers, using your mentor's API key. Google processes this data under its own terms and may process it outside South Africa.</li>
  <li><strong>PayFast:</strong> to process payments you make.</li>
  <li><strong>Hosting provider:</strong> our servers are operated by a hosting company that stores data on our behalf.</li>
  <li>Authorities, where the law requires it.</li>
</ul>
<p>Where information is transferred outside South Africa (for example to Google), we rely on the recipient being bound by laws, binding agreements or corporate rules that give a level of protection substantially similar to POPIA, as required by section 72 of POPIA.</p>

<h2>5. How long we keep it</h2>
<p>We keep account and usage records while you use the app and for up to 24 months after your last activity, payment records for at least 5 years as required by tax law, and security logs for a short period (usually days). You can ask us to delete your account earlier (see section 7).</p>

<h2>6. Security</h2>
<p>We use HTTPS for all traffic, hash passwords and login tokens, encrypt mentors' AI keys at rest, and restrict dashboard access to authorised mentors. No system is perfectly secure; if we become aware of a breach that affects you, we will notify you and the Information Regulator as POPIA requires.</p>

<h2>7. Your rights</h2>
<p>You may ask for access to the personal information we hold about you, ask us to correct or delete it, object to processing, and withdraw consent where processing is based on consent. Email <a href="mailto:<?= e($contact) ?>"><?= e($contact) ?></a> from the address linked to your account, or include your device ID shown in the app's settings. You also have the right to complain to the Information Regulator (South Africa): <a href="https://inforegulator.org.za" target="_blank" rel="noopener">inforegulator.org.za</a>.</p>

<h2>8. Children</h2>
<p>The app is intended for adults (18+). We do not knowingly collect information from children. If you believe a child has used the app, contact us and we will delete the information.</p>

<h2>9. Changes</h2>
<p>We may update this policy. The date at the top shows the latest version; material changes will be announced in the app.</p>
</div>
</main>
<?php
site_footer();
