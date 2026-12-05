<?php
require_once __DIR__ . '/includes/site.php';
site_session();

$isApplicationPost = ($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'POST';
$applicationId = $_POST['application_id'] ?? '';
if (!is_string($applicationId) || !preg_match('/\A[a-f0-9]{32}\z/', $applicationId)) {
    $applicationId = random_hex(16);
}

$applicationSent = false;
$applicationStatus = 200;
$applicationErrors = [];
$applicationConsent = !empty($_POST['consent']);
$old = ['name' => '', 'email' => '', 'phone' => '', 'business_name' => '', 'students' => '', 'message' => ''];

if ($isApplicationPost) {
    foreach ($old as $key => $_) {
        $old[$key] = clean_str($_POST[$key] ?? '', $key === 'message' ? 3000 : 190);
    }
    $token = $_POST['csrf'] ?? '';
    if (!is_string($token) || !hash_equals($_SESSION['pub_csrf'], $token)) {
        $applicationErrors['form'] = 'Your session expired. Please submit the form again.';
        $applicationStatus = 403;
    } elseif (!empty($_POST['website']) || isset($_SESSION['pub_applications'][$applicationId])) {
        $applicationSent = true;
    } else {
        if ($old['name'] === '') {
            $applicationErrors['name'] = 'Enter your name.';
        }
        if (!filter_var($old['email'], FILTER_VALIDATE_EMAIL)) {
            $applicationErrors['email'] = 'Enter a valid email address.';
        }
        if (!$applicationConsent) {
            $applicationErrors['consent'] = 'Please agree to be contacted about your application.';
        }

        if ($applicationErrors) {
            $applicationStatus = 422;
        } else {
            try {
                if (!rate_limit_hit('apply', 'ip:' . client_ip(), 5, 3600)) {
                    $applicationErrors['form'] = 'Too many applications from your connection. Please try again later.';
                    $applicationStatus = 429;
                } else {
                    db_exec(
                        'INSERT INTO mentor_applications (name, email, phone, business_name, students, message, status, ip, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)',
                        [$old['name'], strtolower($old['email']), substr($old['phone'], 0, 30) ?: null, substr($old['business_name'], 0, 120) ?: null, substr($old['students'], 0, 40) ?: null, $old['message'] ?: null, 'new', client_ip(), now()]
                    );
                    $applicationSent = true;

                    // The public session stays locked during the save, so a retry after a lost response can only save once.
                    $_SESSION['pub_applications'][$applicationId] = true;
                    $_SESSION['pub_applications'] = array_slice($_SESSION['pub_applications'], -16, null, true);
                }
            } catch (PDOException $error) {
                error_log('Mentor application could not be saved (database error ' . $error->getCode() . ').');
                $applicationErrors['form'] = 'We couldn’t send your application. Your answers are still here. Please try again.';
                $applicationStatus = 503;
            }

            if ($applicationSent) {
                $to = setting_get('contact_email', SUPPORT_EMAIL);
                if ($to !== '' && filter_var($to, FILTER_VALIDATE_EMAIL)) {
                    @mail($to, 'New MentorApp mentor application', "Name: {$old['name']}\nEmail: {$old['email']}\nPhone: {$old['phone']}\nBusiness: {$old['business_name']}\nStudents: {$old['students']}\n\n{$old['message']}", 'From: ' . MAIL_FROM);
                }
            }
        }
    }

    if (($_SERVER['HTTP_ACCEPT'] ?? '') === 'application/json') {
        http_response_code($applicationStatus);
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode([
            'sent' => $applicationSent,
            'errors' => (object) $applicationErrors,
            'csrf' => $_SESSION['pub_csrf'],
        ]);
        exit;
    }
}
$homeDescription = 'Launch a branded app for your members, publish a page where new people can discover what you offer, and manage your content, updates and tools from one dashboard.';
$demoBrand = 'Luma Collective';
$demoInitials = 'LC';
$demoMentorCode = 'LUMA-DEMO';

site_header(
    'MentorApp — Give your community an app with your name on it',
    $homeDescription,
    ['home' => true]
);
require __DIR__ . '/includes/home-hero.php';
?>

<section id="features" class="section home-features" aria-labelledby="features-title" tabindex="-1">
  <div class="home-container">
    <h2 id="features-title">Everything your members need, one app</h2>
    <p class="home-features-intro">Bring your content, updates and tools together in a member app under your brand.</p>
    <div class="features">
      <article class="feature">
        <h3><span class="home-offer-icon" aria-hidden="true"><span class="preview-icon feature-icon-phone"></span></span>Your branded app</h3>
        <p>Add your name, logo, colours and splash screen, then choose from five app styles. Update your branding from your dashboard and your members see the changes in their app.</p>
      </article>
      <article id="ai-tools" class="feature">
        <h3><span class="home-offer-icon" aria-hidden="true"><span class="preview-icon feature-icon-scan"></span></span>AI Chart Scanner</h3>
        <p>Members can take a picture of a chart and get a plain-language breakdown of trends, key levels and potential setups based on your instructions. Connect your own Google Gemini key to manage your AI usage and costs.</p>
        <?php site_trading_notice(); ?>
      </article>
      <article class="feature">
        <h3><span class="home-offer-icon" aria-hidden="true"><span class="preview-icon feature-icon-bot"></span></span>AI Analysis Bot</h3>
        <p>Give members a bot that monitors charts on their phone and explains patterns as they develop. Members unlock access with their bot licence key.</p>
      </article>
      <article class="feature">
        <h3><span class="home-offer-icon" aria-hidden="true"><span class="preview-icon preview-icon-bell"></span></span>Mentor updates</h3>
        <p>Share analysis notes, announcements and programme updates from your dashboard. Members can find them in your branded app.</p>
      </article>
      <article class="feature">
        <h3><span class="home-offer-icon" aria-hidden="true"><span class="preview-icon preview-icon-book"></span></span>Lessons &amp; AI Tutor</h3>
        <p>Give members access to built-in lessons and let them ask questions as they learn. The AI Tutor answers in the context of the lesson they’re working through.</p>
      </article>
      <article id="shop" class="feature">
        <h3><span class="home-offer-icon" aria-hidden="true"><span class="preview-icon feature-icon-tokens"></span></span>AI Tokens &amp; Subscriptions</h3>
        <p>Offer scan packs and subscriptions in rand through PayFast. Members use AI tokens as credits for scans. Give members free scans or share redeem codes during webinars.</p>
      </article>
    </div>
  </div>
</section>

<?php require __DIR__ . '/includes/home-how.php'; ?>

<section id="pricing" class="section home-pricing" aria-labelledby="pricing-title" tabindex="-1">
  <div class="home-container pricing-layout">
    <div class="pricing-intro">
      <h2 id="pricing-title">Pricing for your community</h2>
      <p>Tell us what you offer and how many people you serve. We’ll send a tailored quote that explains what’s included.</p>
      <a class="btn btn-primary pricing-cta" href="#apply">Get a Quote</a>
    </div>
    <div class="card pricing-details">
      <h3>What we can discuss in your quote</h3>
      <ul class="pricing-topics">
        <li>Your branded member app and mentor dashboard</li>
        <li>Your public page to help new people discover what you offer</li>
        <li>AI tokens, which are usage credits for supported AI tools</li>
      </ul>
      <p class="pricing-billing">Mentors can buy AI scan bundles in rand for their scan pool. Member scan packs and subscriptions are billed separately and don’t draw from that pool.</p>
    </div>
  </div>
</section>

<?php require __DIR__ . '/includes/home-application.php'; ?>
<?php
site_footer();
