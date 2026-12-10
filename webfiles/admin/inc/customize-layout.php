<?php
/** Layout controls inside the app customization form. */
$toolNames = array_map(static fn(array $tool): string => $tool['title'], LAYOUT_TOOL_DEFAULTS);
$toolNames['scanner'] = $mentor['scanner_name'] ?: $toolNames['scanner'];
$toolModules = ['scanner' => 'mod_scanner', 'bot' => 'mod_bot', 'academy' => 'mod_education'];

$templates = [
    'command' => ['Command', 'Licence or channel card first, then a two-column tools grid.'],
    'compact' => ['Compact', 'Stack tools in full-width rows.'],
    'focus' => ['Focus', 'Move the tools above the licence or channel card.'],
];
$appearance = ['background' => 'Background', 'centre' => 'Centre image', 'cards' => 'Cards & corners', 'font' => 'Font', 'icons' => 'Icons', 'motion' => 'Motion'];

function layout_radio_options(string $name, string $label, array $options, array $layout): void
{
    ?>
    <fieldset class="layout-radio-options">
      <legend><?= h($label) ?></legend>
      <?php foreach ($options as $value => $text): ?>
        <label><input type="radio" name="<?= h($name) ?>" value="<?= h($value) ?>"<?= $layout[$name] === $value ? ' checked' : '' ?>> <span><?= h($text) ?></span></label>
      <?php endforeach; ?>
    </fieldset>
    <?php
}
?>
      <div class="layout-appearance-nav" role="group" aria-label="Appearance options" data-layout-appearance hidden>
        <?php foreach ($appearance as $key => $label): ?>
          <button class="branding-shortcut" type="button" data-layout-edit="<?= h($key) ?>" aria-pressed="false" aria-controls="branding-editor"><?= h($label) ?></button>
        <?php endforeach; ?>
      </div>
        <div data-layout-panel="template">
          <fieldset class="layout-templates" data-legacy-template>
            <legend>Student home template</legend>
            <?php foreach ($templates as $value => [$title, $description]): ?>
              <label class="layout-template">
                <input type="radio" name="home_template" value="<?= h($value) ?>"<?= $layout['home_template'] === $value ? ' checked' : '' ?>>
                <span class="layout-template-icon" data-mini-template="<?= h($value) ?>" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></span>
                <span><strong><?= h($title) ?></strong><small><?= h($description) ?></small></span>
              </label>
            <?php endforeach; ?>
          </fieldset>
          <button type="button" class="btn btn-sm layout-edit-content" data-brand-edit="style" aria-controls="branding-editor" aria-pressed="false" data-brand-enhanced hidden>Choose a home design</button>
          <button type="button" class="btn btn-sm layout-edit-content" data-layout-edit="content" aria-controls="branding-editor" aria-pressed="false" data-brand-enhanced hidden>Edit home content</button>
        </div>

        <div data-layout-panel="content">
          <label class="inline"><input type="checkbox" name="show_greeting" value="1"<?= $layout['show_greeting'] ? ' checked' : '' ?>> Show the home greeting</label>
          <label class="layout-hero-label" for="layout-hero-label">Active channel label</label>
          <input type="text" id="layout-hero-label" name="hero_label" maxlength="<?= LAYOUT_HERO_LABEL_MAX ?>" value="<?= h($layout['hero_label']) ?>">
        </div>

        <div data-layout-panel="centre">
          <div class="layout-background-upload">
            <label for="layout-centre-image">Smart centre image</label>
            <input type="file" id="layout-centre-image" name="centre_image" accept="image/jpeg,image/png,image/webp,image/gif" aria-describedby="layout-centre-help">
            <p class="muted small" id="layout-centre-help">Use a wide photo for the top of your Smart home screen. Up to <?= h($maxUploadMb) ?> MB.</p>
            <label class="inline" data-brand-current="centre_image"<?= $brand['centre_image_url'] ? '' : ' hidden' ?>><input type="checkbox" name="remove_centre_image" value="1"<?= $remove['centre_image'] ? ' checked' : '' ?>> Remove centre image</label>
          </div>
        </div>

        <div data-layout-panel="background">
          <div class="layout-background-upload">
            <label for="layout-background-image">Background image</label>
            <input type="file" id="layout-background-image" name="background_image" accept="image/jpeg,image/png,image/webp,image/gif" aria-describedby="layout-background-help">
            <p class="muted small" id="layout-background-help">Used behind your home screen. Some designs also use it on the rotating channel card. Up to <?= h($maxUploadMb) ?> MB.</p>
            <label class="inline" data-brand-current="background_image"<?= $brand['background_image_url'] ? '' : ' hidden' ?>><input type="checkbox" name="remove_background_image" value="1"<?= $remove['background_image'] ? ' checked' : '' ?>> Remove background image</label>
          </div>
          <p class="muted small" data-smart-background-help hidden>Smart uses a solid backdrop or a custom background image.</p>
          <?php layout_radio_options('background', 'Screen background', ['image' => 'Custom image', 'landscape' => 'Landscape', 'aurora' => 'Aurora', 'stars' => 'Stars', 'gradient' => 'Gradient', 'solid' => 'Solid'], $layout); ?>
          <button class="btn btn-sm layout-edit-content" type="button" data-brand-edit="colours" aria-pressed="false" aria-controls="branding-editor" data-brand-enhanced hidden>Edit brand colours</button>
          <button class="btn btn-sm layout-edit-content" type="button" data-brand-edit="splash" aria-pressed="false" aria-controls="branding-editor" data-brand-enhanced hidden>Edit splash image</button>
        </div>

        <div class="layout-cards-options" data-layout-panel="cards">
          <?php layout_radio_options('card_style', 'Card finish', ['glass' => 'Glass', 'solid' => 'Solid', 'outline' => 'Outline', 'elevated' => 'Elevated'], $layout); ?>
          <?php layout_radio_options('corner', 'Corner shape', ['sharp' => 'Sharp', 'rounded' => 'Rounded', 'pill' => 'Pill'], $layout); ?>
        </div>

        <div data-layout-panel="font">
          <?php layout_radio_options('font', 'App font', ['system' => 'System', 'rounded' => 'Rounded', 'condensed' => 'Condensed', 'serif' => 'Serif', 'mono' => 'Mono'], $layout); ?>
        </div>

        <div data-layout-panel="icons">
          <?php layout_radio_options('icon_style', 'Tool icons', ['gradient' => 'Gradient', 'outline' => 'Outline', 'solid' => 'Solid'], $layout); ?>
        </div>

        <div data-layout-panel="motion">
          <?php layout_radio_options('motion', 'App motion', ['full' => 'Full motion', 'reduced' => 'Reduced'], $layout); ?>
        </div>

        <div data-layout-panel="dock">
          <?php layout_radio_options('dock', 'Navigation dock', ['floating' => 'Floating', 'classic' => 'Classic'], $layout); ?>
        </div>

        <div data-layout-panel="tools">
          <button class="btn btn-sm layout-all-tools" type="button" data-layout-edit="tools" data-layout-all-tools aria-pressed="false" aria-controls="branding-editor" hidden>All tools</button>
          <ol class="layout-tools-list" id="toolsList">
            <?php foreach ($layout['tools_order'] as $tool):
                $labels = $layout['tool_labels'][$tool];
                $disabledModule = isset($toolModules[$tool]) && (int) $mentor[$toolModules[$tool]] !== 1;
            ?>
              <li data-layout-tool="<?= h($tool) ?>">
                <input type="hidden" name="tools_order[]" value="<?= h($tool) ?>">
                <div class="layout-tool-row">
                  <span class="layout-tool-handle" draggable="true" aria-hidden="true" title="Drag to reorder">⠿</span>
                  <button type="button" class="layout-tool-select" data-layout-edit="tool-<?= h($tool) ?>" aria-pressed="false" aria-controls="branding-editor"><?= h($toolNames[$tool]) ?></button>
                  <button type="button" class="btn btn-sm" data-move="-1" aria-label="Move <?= h($toolNames[$tool]) ?> up">↑</button>
                  <button type="button" class="btn btn-sm" data-move="1" aria-label="Move <?= h($toolNames[$tool]) ?> down">↓</button>
                </div>
                <div class="layout-tool-fields" data-layout-tool-fields>
                  <?php if ($disabledModule): ?><p class="muted small">This tool is off in <a href="settings.php">Modules &amp; support</a>.</p><?php endif; ?>
                  <label>Title <input type="text" name="tool_labels[<?= h($tool) ?>][title]" maxlength="<?= LAYOUT_TITLE_MAX ?>" value="<?= h($labels['title']) ?>" placeholder="<?= h($toolNames[$tool]) ?>" data-layout-tool-title></label>
                  <label>Subtitle <input type="text" name="tool_labels[<?= h($tool) ?>][subtitle]" maxlength="<?= LAYOUT_SUBTITLE_MAX ?>" value="<?= h($labels['subtitle']) ?>" placeholder="<?= h(LAYOUT_TOOL_DEFAULTS[$tool]['subtitle']) ?>" data-layout-tool-subtitle></label>
                </div>
              </li>
            <?php endforeach; ?>
          </ol>
        </div>
