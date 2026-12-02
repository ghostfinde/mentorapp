<?php
require_once __DIR__ . '/includes/site.php';
$contact = setting_get('contact_email', SUPPORT_EMAIL);
site_header('Terms of use · MentorApp', 'Terms of use for the MentorApp app and website.');
?>
<main class="section">
<div class="container narrow prose">
<h1>Terms of use</h1>
<p class="muted">Last updated: <?= e(date('j F Y', filemtime(__FILE__))) ?></p>

<p>These terms apply to the MentorApp mobile app, the website mentorapp.co.za and the mentor dashboard (together, the "Service"). By using the Service you agree to them. If you do not agree, do not use the Service.</p>

<h2>1. What MentorApp is</h2>
<p>MentorApp is a technology platform that lets independent trading mentors and academies ("mentors") offer a branded educational app to their students. Each mentor is independent of MentorApp and is responsible for their own content, signals, lessons, prices and communications.</p>

<h2>2. Education only — no financial advice</h2>
<p><strong>Nothing in the Service is financial, investment, tax or legal advice, or a recommendation to buy or sell any financial product.</strong> AI chart analyses, signals, bot output, lessons, news and messages are provided for educational and informational purposes only. MentorApp is not an authorised financial services provider under the Financial Advisory and Intermediary Services Act, 2002 (FAIS), and does not provide advice or intermediary services. If your mentor provides services that require FSCA authorisation, that is solely the mentor's responsibility.</p>

<h2>3. Risk warning</h2>
<p>Trading foreign exchange, CFDs, cryptocurrencies and other leveraged products carries a high level of risk and may not be suitable for everyone. You can lose more than your initial deposit. Past performance and AI-generated analysis do not guarantee future results. AI output can be wrong, incomplete or misread the chart. Only trade with money you can afford to lose, and consider getting independent advice from an authorised financial adviser. You are solely responsible for your trading decisions.</p>

<h2>4. Eligibility and accounts</h2>
<p>You must be 18 or older. Keep your login details and licence keys confidential; you are responsible for activity on your account and devices. Licences may be limited to a number of devices.</p>

<h2>5. Scans, subscriptions and payments</h2>
<ul>
  <li>Scan balances and subscriptions belong to the mentor whose code you used and cannot be transferred to another mentor.</li>
  <li>A scan is deducted only when the AI returns a valid analysis.</li>
  <li>Prices are in South African rand and payments are processed by PayFast. A subscription extends from the later of the purchase date or your current expiry date.</li>
  <li>Digital content is delivered immediately on payment. Refund requests for scans or subscriptions should be directed to your mentor; where the Consumer Protection Act or Electronic Communications and Transactions Act gives you a right to a refund or cooling-off, that right is not affected.</li>
  <li>Free scans and redeem codes have no cash value and may expire or be revoked if misused.</li>
</ul>

<h2>6. Acceptable use</h2>
<p>You may not misuse the Service, including: attempting to obtain free scans or codes fraudulently, reverse engineering or overloading the Service, sharing licence keys beyond their device limit, posting unlawful, abusive, misleading or infringing content in the community, or using the Service to promote investment schemes. We or your mentor may suspend access for breaches.</p>

<h2>7. Mentors</h2>
<p>Mentors using the dashboard agree to provide accurate information, to supply and pay for their own AI API key, to comply with applicable law (including FAIS, POPIA and consumer protection law), to not make misleading performance claims, and to handle their students' information lawfully.</p>

<h2>8. Availability and changes</h2>
<p>We aim to keep the Service available but do not guarantee uninterrupted or error-free operation. Third-party services (AI providers, PayFast, brokers) may be unavailable. We may change or discontinue features.</p>

<h2>9. Liability</h2>
<p>To the extent permitted by law, MentorApp is not liable for trading losses, lost profits, or indirect or consequential damages arising from the Service, AI output, signals or mentor content. Our total liability for any claim is limited to the amount you paid through the Service in the 3 months before the claim. Nothing in these terms limits liability that cannot be limited under South African law.</p>

<h2>10. Privacy</h2>
<p>Our <a href="privacy.php">privacy policy</a> explains how we process personal information.</p>

<h2>11. Governing law</h2>
<p>These terms are governed by the laws of the Republic of South Africa. Contact: <a href="mailto:<?= e($contact) ?>"><?= e($contact) ?></a>.</p>
</div>
</main>
<?php
site_footer();
