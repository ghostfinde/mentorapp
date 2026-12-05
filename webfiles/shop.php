<?php
require_once __DIR__ . '/includes/site.php';

$solutions = [
    [
        'category' => 'For mentors and academies',
        'title' => 'Branded student app',
        'description' => 'Give students a learning space with your academy’s name, logo, lessons, and updates.',
    ],
    [
        'category' => 'For prospective students',
        'title' => 'Public programme page',
        'description' => 'Show what you teach, who it’s for, and how prospective students can join.',
    ],
    [
        'category' => 'For trading mentors',
        'title' => 'Trading tools',
        'description' => 'Add AI chart scanning, signals, and MT5 integration to your academy’s app.',
        'trading_notice' => true,
    ],
];
$support = setting_get('contact_email', SUPPORT_EMAIL) ?: SUPPORT_EMAIL;

site_header('Shop MentorApp Solutions', 'Explore branded apps, programme pages, and trading tools for mentors and academies.', ['active' => 'shop']);
?>
<main class="site-light">
  <div class="container solutions-shop">
    <div class="solutions-intro">
      <h1>MentorApp solutions</h1>
      <p>Explore the tools you can add to your mentoring business. Ask us about pricing and setup for your academy.</p>
    </div>
    <div class="solutions-grid">
      <?php foreach ($solutions as $solution): ?>
        <article class="solution-card">
          <p class="solution-category"><?= e($solution['category']) ?></p>
          <h2><?= e($solution['title']) ?></h2>
          <p><?= e($solution['description']) ?></p>
          <?php if (!empty($solution['trading_notice'])) site_trading_notice(); ?>
          <a class="btn" href="mailto:<?= e($support) ?>?subject=<?= e(rawurlencode('MentorApp enquiry: ' . $solution['title'])) ?>">Enquire about <?= e(strtolower($solution['title'])) ?></a>
        </article>
      <?php endforeach; ?>
    </div>
  </div>
</main>
<?php
site_footer();
