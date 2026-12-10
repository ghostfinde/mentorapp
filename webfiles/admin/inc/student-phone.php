<?php
/** Android student home preview used by the app customization editor. */
$signals = (int) $mentor['mod_signals'] === 1;
$scanner = (int) $mentor['mod_scanner'] === 1;
$news = (int) $mentor['mod_news'] === 1;
$education = (int) $mentor['mod_education'] === 1;
$moduleColumns = ['scanner' => 'mod_scanner', 'bot' => 'mod_bot', 'pulse' => 'mod_scanner', 'academy' => 'mod_education'];
$headlines = $news ? db_all('SELECT title FROM news WHERE mentor_id = ? AND published = 1 ORDER BY id DESC LIMIT 2', [$mid]) : [];
$plansAvailable = (bool) db_val('SELECT id FROM subscription_plans WHERE mentor_id = ? AND active = 1 LIMIT 1', [$mid]);
$visibleTools = array_filter($layout['tools_order'], static fn(string $tool): bool =>
    !isset($moduleColumns[$tool]) || (int) $mentor[$moduleColumns[$tool]] === 1
);
$wideTools = [];
foreach (array_chunk($layout['tools_order'], 2) as $pair) {
    $visiblePair = array_intersect($pair, $visibleTools);
    if (count($visiblePair) === 1) {
        $wideTools[] = reset($visiblePair);
    }
}
$toolIcons = ['scanner' => 'scan', 'bot' => 'bot', 'pulse' => 'pulse', 'academy' => 'academy'];
$statuses = ['scanner' => (int) $mentor['free_scans'] > 0 ? '✦ ' . (int) $mentor['free_scans'] . ' free scans to start' : '✦ Uses your scan balance',
    'bot' => '✦ Uses your scan balance', 'pulse' => 'Forex · Synthetics'];
$freeScans = (int) $mentor['free_scans'];
$compactStatuses = [
    'scanner' => match (true) {
        $freeScans === 1 => '1 free scan',
        $freeScans > 0 => "$freeScans free scans",
        default => 'Scan credits',
    },
    'bot' => 'Scan credits',
    'pulse' => 'Forex · Synthetics',
    'academy' => 'Lessons',
];
$hour = (int) date('G');
$greeting = match (true) {
    $hour >= 5 && $hour <= 11 => 'Good morning',
    $hour >= 12 && $hour <= 16 => 'Good afternoon',
    $hour >= 17 && $hour <= 21 => 'Good evening',
    default => 'Markets never sleep',
};

$iconPaths = [
    'home' => '<path d="M4,10.5L12,4l8,6.5V19a1,1 0 0,1 -1,1h-4.5v-5.5h-5V20H5a1,1 0 0,1 -1,-1z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'terminal' => '<path d="M4.5,5h15A1.5,1.5 0 0,1 21,6.5v11a1.5,1.5 0 0,1 -1.5,1.5h-15A1.5,1.5 0 0,1 3,17.5v-11A1.5,1.5 0 0,1 4.5,5z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M7,10l3,2.5L7,15M12.5,15H17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'user' => '<path d="M12,12a4,4 0 1,0 0,-8a4,4 0 1,0 0,8zM4.5,20c0.8,-3.6 3.8,-6 7.5,-6s6.7,2.4 7.5,6" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'help' => '<path d="M12,21a9,9 0 1,0 0,-18a9,9 0 1,0 0,18z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M9.5,9.5a2.5,2.5 0 1,1 3.5,2.3c-0.6,0.3 -1,0.9 -1,1.6v0.6M12,17v0.1" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'store' => '<path d="M4,9h16l-1.2,9.5a1.5,1.5 0 0,1 -1.5,1.3H6.7a1.5,1.5 0 0,1 -1.5,-1.3z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M8.5,9V7.5a3.5,3.5 0 0,1 7,0V9" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'chat' => '<path d="M5,5h14a1.5,1.5 0 0,1 1.5,1.5v9A1.5,1.5 0 0,1 19,17H10l-4.5,3.5V17H5a1.5,1.5 0 0,1 -1.5,-1.5v-9A1.5,1.5 0 0,1 5,5z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'settings' => '<path d="M12,15a3,3 0 1,0 0,-6a3,3 0 1,0 0,6z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M19.4,13.5l1.6,1.2l-2,3.4l-1.9,-0.7a7.5,7.5 0 0,1 -2,1.2L14.8,20.5h-4l-0.3,-1.9a7.5,7.5 0 0,1 -2,-1.2l-1.9,0.7l-2,-3.4l1.6,-1.2a7.6,7.6 0 0,1 0,-2.6L4.6,9.7l2,-3.4l1.9,0.7a7.5,7.5 0 0,1 2,-1.2l0.3,-1.9h4l0.3,1.9a7.5,7.5 0 0,1 2,1.2l1.9,-0.7l2,3.4l-1.6,1.2a7.6,7.6 0 0,1 0,2.6z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'key' => '<path d="M8,15.5a3.5,3.5 0 1,0 0,-7a3.5,3.5 0 1,0 0,7zM11.5,12H21M18,12v3M15,12v2" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'scan' => '<path d="M4,8V5.5A1.5,1.5 0 0,1 5.5,4H8M16,4h2.5A1.5,1.5 0 0,1 20,5.5V8M20,16v2.5A1.5,1.5 0 0,1 18.5,20H16M8,20H5.5A1.5,1.5 0 0,1 4,18.5V16" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M7,15l3,-3l2.5,2l4.5,-5" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M4,12h16" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" stroke-opacity="0.35"/>',
    'bot' => '<path d="M7,9h10a3,3 0 0,1 3,3v4a3,3 0 0,1 -3,3H7a3,3 0 0,1 -3,-3v-4a3,3 0 0,1 3,-3z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M12,9V5.5M12,4.5m-1.2,0a1.2,1.2 0 1,0 2.4,0a1.2,1.2 0 1,0 -2.4,0" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M9.5,13.5v1M14.5,13.5v1M2,13v2M22,13v2" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'pulse' => '<path d="M3,12h3.5l2,-5l3.5,10l2.5,-7l1.5,2H21" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'academy' => '<path d="M2.5,9.5L12,5l9.5,4.5L12,14z" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M6.5,11.6V16c0,1.2 2.5,2.5 5.5,2.5s5.5,-1.3 5.5,-2.5v-4.4M21.5,9.5v5" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'play' => '<path d="M8,5v14l11,-7z" fill="currentColor"/>',
    'power' => '<path d="M12,3.5v8" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M7,6.5a7,7 0 1,0 10,0" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'pairs' => '<path d="M5,8h12l-3,-3M19,16H7l3,3" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
    'signal' => '<path d="M12,13.5m-1.5,0a1.5,1.5 0 1,0 3,0a1.5,1.5 0 1,0 -3,0" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/><path d="M8.5,10a5,5 0 0,0 0,7M15.5,10a5,5 0 0,1 0,7M5.5,7a9,9 0 0,0 0,13M18.5,7a9,9 0 0,1 0,13" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>',
];
// The same paths and stroke widths as the app's ic_os_* vector drawables.
$icon = static fn(string $key): string => '<svg viewBox="0 0 24 24" aria-hidden="true" class="student-phone-icon">' . $iconPaths[$key] . '</svg>';
$edit = static function (string $key, string $label, string $alternate = '', string $alternateLabel = ''): string {
    $attributes = ' type="button" data-brand-edit="' . h($key) . '" data-brand-label="' . h($label) . '" aria-pressed="false" aria-controls="branding-editor" aria-label="' . h($label) . '"';
    if ($alternate !== '') {
        $attributes .= ' data-layout-edit="' . h($alternate) . '" data-layout-label="' . h($alternateLabel) . '"';
    }
    return $attributes;
};
$marker = '<span class="branding-edit-mark" aria-hidden="true">✎</span>';
$logo = '<img data-brand-logo src="' . h($logoUrl ?: $logoPlaceholder) . '" alt="">';
$centreFallback = site_url('assets/smart-robot-centre-red.jpg');
$centreUrl = $remove['centre_image'] ? null : $brand['centre_image_url'];
?>
<div class="branding-phone-home" id="brand-home" data-brand-preview="home"
     data-design="<?= h($layout['design'] ?? '') ?>" data-template="<?= h($layout['home_template']) ?>" data-card="<?= h($layout['card_style']) ?>"
     data-corner="<?= h($layout['corner']) ?>" data-background="<?= h($layout['background']) ?>"
     data-font="<?= h($layout['font']) ?>" data-icon="<?= h($layout['icon_style']) ?>" data-motion="<?= h($layout['motion']) ?>">
  <div class="branding-phone-scroll">
    <div class="branding-phone-header" data-home-section="brand">
      <button class="branding-hotspot branding-phone-logo"<?= $edit('logo', 'Edit logo') ?>><?= $logo ?><?= $marker ?></button>
      <button class="branding-hotspot branding-phone-name"<?= $edit('name', 'Edit app name', 'content', 'Edit home greeting') ?>>
        <small data-layout-greeting<?= $layout['show_greeting'] ? '' : ' hidden' ?>><?= h($greeting) ?></small>
        <strong data-brand-name><?= h($brandName) ?></strong><?= $marker ?>
      </button>
      <div class="student-phone-header-controls">
        <span class="student-phone-header-actions" aria-hidden="true">
          <?php if ($scanner): ?><span><?= $icon('store') ?></span><?php endif; ?>
          <?php if (!empty($mentor['support_whatsapp'])): ?><span><?= $icon('chat') ?></span><?php endif; ?>
        </span>
        <button class="branding-hotspot branding-phone-header-colour"<?= $edit('header', 'Edit header and background colour', 'background', 'Edit screen background') ?>><?= $icon('settings') ?><?= $marker ?></button>
      </div>
    </div>

    <div class="student-smart-centre" data-home-section="centre"<?= ($layout['design'] ?? '') === 'smart' ? '' : ' hidden' ?>>
      <img class="student-smart-photo" data-brand-centre data-fallback="<?= h($centreFallback) ?>" src="<?= h($centreUrl ?: $centreFallback) ?>" alt="">
      <button class="branding-hotspot student-smart-centre-edit" type="button" data-layout-edit="centre"
              aria-pressed="false" aria-controls="branding-editor" aria-label="Edit Smart centre image"><?= $marker ?></button>
    </div>

    <?php if ($scanner || $education || $plansAvailable): ?>
      <div class="student-design-shortcuts" data-home-section="quick" hidden>
        <?php if ($scanner): ?><span data-welcome-shortcut>Scan chart</span><?php endif; ?>
        <?php if ($education): ?><span>Lessons</span><?php endif; ?>
        <?php if ($scanner): ?><span>AI tokens</span><?php endif; ?>
        <?php if ($plansAvailable): ?><span>Subscriptions</span><?php endif; ?>
      </div>
    <?php endif; ?>
    <?php if ($education): ?>
      <section class="student-design-panel" data-home-section="featured" hidden>
        <span class="student-featured-glyph" aria-hidden="true"><?= $icon('academy') ?></span>
        <small>Featured lesson</small>
        <strong>What Is Trading?</strong>
        <small class="student-featured-action">Sample lesson · Open lesson</small>
      </section>
    <?php endif; ?>
    <?php if ($news): ?>
      <section class="student-design-panel" data-home-section="updates" hidden>
        <strong>Mentor updates</strong>
        <?php if (!$headlines): ?><small class="student-updates-empty">Your mentor’s updates will appear here.</small><?php endif; ?>
        <?php foreach ($headlines as $headline): ?>
          <span class="student-update-headline"><?= h($headline['title']) ?></span>
        <?php endforeach; ?>
        <small class="student-updates-action">View updates</small>
      </section>
    <?php endif; ?>

    <div class="student-phone-hero" data-layout-hero data-home-section="channel" data-signal-channel="<?= $signals ? 'true' : 'false' ?>">
      <div class="branding-phone-welcome" data-layout-channel-state="welcome">
        <span class="student-phone-orbit" aria-hidden="true"><span></span><?= $logo ?></span>
        <div class="student-welcome-footer">
          <strong data-brand-name><?= h($brandName) ?></strong>
          <?php if ($signals): ?>
            <small>Connect your mentor’s signal channel to let trades flow straight to your MetaTrader.</small>
            <button class="branding-hotspot branding-phone-action"<?= $edit('accent', 'Edit button colour', 'content', 'Edit home content') ?>><?= $icon('key') ?>Activate a licence key<?= $marker ?></button>
          <?php else: ?>
            <small data-design-tagline<?= empty($brand['tagline']) ? ' hidden' : '' ?>><?= h($brand['tagline'] ?? '') ?></small>
          <?php endif; ?>
        </div>
      </div>
      <?php if ($signals): ?>
        <?php $utilities = '<span>' . $icon('pairs') . ' Pairs</span><span>' . $icon('signal') . ' Feed</span>'; ?>
        <button class="branding-hotspot student-phone-channel"<?= $edit('content', 'Edit channel label') ?> data-layout-channel-state="channel" hidden>
          <span class="student-phone-orbit" aria-hidden="true"><span></span><?= $logo ?></span>
          <span class="student-channel-footer">
            <span class="student-channel-identity">
              <small data-layout-hero-label<?= $layout['hero_label'] === '' ? ' hidden' : '' ?>><?= h($layout['hero_label']) ?></small>
              <strong<?= $channelName ? '' : ' data-brand-name' ?>><?= h($channelName ?: $brandName) ?></strong>
              <small>Powered by <span data-brand-name><?= h($brandName) ?></span></small>
            </span>
            <span class="student-channel-topline">
              <span class="student-channel-status"><span class="student-channel-state">Stopped</span><span class="student-channel-pairs"> · All pairs</span></span>
              <span class="student-smart-shortcuts" aria-hidden="true"><?= $utilities ?></span>
            </span>
            <span class="student-channel-actions" aria-hidden="true">
              <span><span class="student-start-power"><?= $icon('power') ?></span><span class="student-start-play"><?= $icon('play') ?></span> Start</span>
              <?= $utilities ?>
            </span>
          </span>
          <?= $marker ?>
        </button>
      <?php endif; ?>
    </div>

    <div class="branding-phone-tools" data-layout-tools-preview data-home-section="tools">
      <button class="branding-hotspot branding-phone-style"<?= $edit('style', 'Edit app style', 'tools', 'Edit tool order') ?>><span data-design-tools-title>Your tools</span><?= $marker ?></button>
      <div class="branding-phone-tool-grid" data-layout-preview-grid>
        <?php foreach ($visibleTools as $tool):
            $wide = in_array($tool, $wideTools, true) ? ' data-layout-wide' : '';
            $default = LAYOUT_TOOL_DEFAULTS[$tool];
            if ($tool === 'scanner' && $mentor['scanner_name']) {
                $default['title'] = $mentor['scanner_name'];
            }
            $label = $layout['tool_labels'][$tool]['title'] ?: $default['title'];
            $subtitle = $layout['tool_labels'][$tool]['subtitle'] ?: $default['subtitle'];
        ?>
          <button class="branding-phone-tool branding-hotspot"<?= $edit('tool-' . $tool, 'Edit ' . $default['title']) ?> data-preview-tool="<?= h($tool) ?>"<?= $wide ?>>
            <span class="student-phone-chip"><?= $icon($toolIcons[$tool]) ?></span>
            <strong data-layout-title data-default="<?= h($default['title']) ?>"><?= h($label) ?></strong>
            <small data-layout-subtitle data-default="<?= h($default['subtitle']) ?>"><?= h($subtitle) ?></small>
            <?php if (isset($statuses[$tool])): ?><small class="student-tool-status"><?= h($statuses[$tool]) ?></small><?php endif; ?>
            <small class="student-tool-status-compact"><?= h($compactStatuses[$tool]) ?></small>
            <?= $marker ?>
          </button>
        <?php endforeach; ?>
      </div>
    </div>

    <div class="student-phone-connect" data-layout-connect data-home-section="connect">
      <small>Connect</small>
      <span>Mentor inbox</span>
      <?php if ($news): ?><span>Community</span><span>Market news</span><?php endif; ?>
    </div>
  </div>

  <button class="branding-hotspot branding-phone-dock"<?= $edit('dock', 'Edit navigation dock') ?> data-dock="<?= h($layout['dock']) ?>">
    <?php foreach (['home' => 'Home', 'terminal' => 'Terminal', 'user' => 'Me', 'help' => 'Help'] as $key => $text): ?>
      <span class="student-dock-item"><?= $icon($key) ?><small><?= h($text) ?></small></span>
    <?php endforeach; ?>
    <?= $marker ?>
  </button>
</div>
