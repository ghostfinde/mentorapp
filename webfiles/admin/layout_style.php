<?php
/** Layout & style: the app's home layout ("Mentor OS") with a live phone preview, plus links to the theme controls. */
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    if (post_str('action', 10) === 'reset') {
        db_exec('UPDATE mentors SET layout_json = NULL, updated_at = ? WHERE id = ?', [now(), $mid]);
        flash('success', 'Layout reset to the defaults.');
        redirect('layout_style.php');
    }
    $labels = [];
    $rawLabels = is_array($_POST['tool_labels'] ?? null) ? $_POST['tool_labels'] : [];
    foreach (LAYOUT_TOOLS as $t) {
        $l = is_array($rawLabels[$t] ?? null) ? $rawLabels[$t] : [];
        $labels[$t] = ['title' => (string) ($l['title'] ?? ''), 'subtitle' => (string) ($l['subtitle'] ?? '')];
    }
    $input = ['show_greeting' => post_bool('show_greeting') === 1, 'hero_label' => (string) post('hero_label', ''),
        'tools_order' => is_array($_POST['tools_order'] ?? null) ? array_values($_POST['tools_order']) : [], 'tool_labels' => $labels];
    foreach (array_keys(LAYOUT_OPTIONS) as $k) {
        $input[$k] = (string) post($k, '');
    }
    $layout = layout_normalize($input); // anything invalid falls back to the default
    db_exec('UPDATE mentors SET layout_json = ?, updated_at = ? WHERE id = ?', [json_encode($layout, JSON_UNESCAPED_UNICODE), now(), $mid]);
    flash('success', "Layout saved. Students see it the next time the app refreshes your config.");
    redirect('layout_style.php');
}

$L = mentor_layout($mentor);
$skinKey = array_key_exists($mentor['skin'], SKINS) ? $mentor['skin'] : 'midnight';
$skin = SKINS[$skinKey];
$accent = is_hex_color($mentor['accent_color']) ? $mentor['accent_color'] : $skin['primary'];
$bg = is_hex_color($mentor['background_color']) ? $mentor['background_color'] : $skin['background'];
$channel = $mentor['default_product_id'] ? db_val('SELECT name FROM products WHERE id = ? AND mentor_id = ?', [$mentor['default_product_id'], $mid]) : null;
$channel = $channel ?: $mentor['app_name'];

$descriptions = [
    'home_template' => ['command' => ['Command', 'Hero channel card on top, tools in a 2-column grid.'],
        'compact' => ['Compact', 'Everything as full-width rows. Denser, more on screen.'],
        'focus' => ['Focus', 'Tools first, channel card below.']],
    'background' => ['aurora' => 'Aurora', 'stars' => 'Stars', 'gradient' => 'Gradient', 'solid' => 'Solid'],
    'card_style' => ['glass' => 'Glass', 'solid' => 'Solid', 'outline' => 'Outline', 'elevated' => 'Elevated'],
    'corner' => ['sharp' => 'Sharp', 'rounded' => 'Rounded', 'pill' => 'Pill'],
    'font' => ['system' => 'System', 'rounded' => 'Rounded', 'condensed' => 'Condensed', 'serif' => 'Serif', 'mono' => 'Mono'],
    'icon_style' => ['gradient' => 'Gradient', 'outline' => 'Outline', 'solid' => 'Solid'],
    'motion' => ['full' => 'Full motion', 'reduced' => 'Reduced'],
    'dock' => ['floating' => 'Floating', 'classic' => 'Classic'],
];
$fontCss = ['system' => 'system-ui, -apple-system, Roboto, sans-serif', 'rounded' => 'ui-rounded, "SF Pro Rounded", Nunito, "Varela Round", system-ui, sans-serif',
    'condensed' => '"Roboto Condensed", "Arial Narrow", sans-serif-condensed, sans-serif', 'serif' => 'Georgia, "Times New Roman", serif',
    'mono' => 'ui-monospace, Menlo, Consolas, monospace'];
$toolIcons = ['scanner' => '◎', 'bot' => '⚙', 'pulse' => '∿', 'academy' => '✎'];
$toolNames = ['scanner' => 'AI Chart Scanner', 'bot' => 'AI-Algo Bot', 'pulse' => 'Market Pulse', 'academy' => 'Academy'];

/** Segmented radio group with a swatch class per option. */
function seg(string $name, array $options, string $current, callable $swatch): string
{
    $html = '<div class="seg" role="radiogroup">';
    foreach ($options as $value => $label) {
        $html .= '<label><input type="radio" name="' . h($name) . '" value="' . h($value) . '"' . ($value === $current ? ' checked' : '') . '>'
            . '<span class="opt">' . $swatch($value) . h($label) . '</span></label>';
    }
    return $html . '</div>';
}

admin_header('Layout & style');
?>
<div class="ls-grid">
<form method="post" id="layoutForm">
  <?= csrf_field() ?>
  <input type="hidden" name="action" value="save">

  <div class="card">
    <h2>Theme</h2>
    <div class="row">
      <span class="skin-swatch" style="background:<?= h($bg) ?>;border-color:<?= h($accent) ?>"><span style="background:<?= h($accent) ?>"></span></span>
      <div><strong><?= h($skin['name']) ?></strong> skin · accent <code><?= h($accent) ?></code> · background <code><?= h($bg) ?></code>
        <div class="muted small">App name, logo, splash, skin and colours live on <a href="branding.php">Branding</a>; modules, scanner name and support on <a href="settings.php">Modules &amp; support</a>; strategies on <a href="strategies.php">Scanner strategies</a>.</div></div>
    </div>
  </div>

  <div class="card">
    <h2>Home template</h2>
    <div class="seg tpl-cards" role="radiogroup">
      <?php foreach ($descriptions['home_template'] as $v => [$title, $text]): ?>
        <label><input type="radio" name="home_template" value="<?= h($v) ?>"<?= $L['home_template'] === $v ? ' checked' : '' ?>>
          <span class="opt"><span class="tpl-mini tpl-<?= h($v) ?>"><?= str_repeat('<i></i>', 5) ?></span><strong><?= h($title) ?></strong><span class="muted small"><?= h($text) ?></span></span></label>
      <?php endforeach; ?>
    </div>

    <h3>Background</h3>
    <?= seg('background', $descriptions['background'], $L['background'], function ($v) { return '<span class="sw sw-' . h($v) . '"></span>'; }) ?>
    <h3>Cards</h3>
    <?= seg('card_style', $descriptions['card_style'], $L['card_style'], function ($v) { return '<span class="sw sw-card sw-' . h($v === 'solid' ? 'solid-card' : $v) . '"></span>'; }) ?>
    <h3>Corners</h3>
    <?= seg('corner', $descriptions['corner'], $L['corner'], function ($v) { return '<span class="sw sw-corner sw-' . h($v) . '"></span>'; }) ?>
    <h3>Font</h3>
    <?= seg('font', $descriptions['font'], $L['font'], function ($v) use ($fontCss) { return '<span class="sw" style="display:flex;align-items:center;justify-content:center;font-family:' . h($fontCss[$v]) . ';color:#fff;font-size:1rem">Aa</span>'; }) ?>
    <h3>Icons</h3>
    <?= seg('icon_style', $descriptions['icon_style'], $L['icon_style'], function ($v) { return '<span class="sw sw-icon sw-i-' . h($v) . '"></span>'; }) ?>
    <div class="grid2">
      <div><h3>Motion</h3><?= seg('motion', $descriptions['motion'], $L['motion'], function ($v) { return ''; }) ?></div>
      <div><h3>Dock</h3><?= seg('dock', $descriptions['dock'], $L['dock'], function ($v) { return ''; }) ?></div>
    </div>
  </div>

  <div class="card">
    <h2>Home content</h2>
    <label class="inline"><input type="checkbox" name="show_greeting" value="1"<?= $L['show_greeting'] ? ' checked' : '' ?>> Show the greeting ("Good morning, …")</label>
    <label class="mt">Hero label (above the channel name, max <?= LAYOUT_HERO_LABEL_MAX ?> characters, blank = none)
      <input type="text" name="hero_label" maxlength="<?= LAYOUT_HERO_LABEL_MAX ?>" value="<?= h($L['hero_label']) ?>"></label>

    <h3>Tools — drag or use the arrows to reorder</h3>
    <p class="muted small">Leave a title or subtitle blank to use the app's default. Tools whose module is switched off are hidden in the app.</p>
    <ol class="tools-list" id="toolsList">
      <?php foreach ($L['tools_order'] as $t): $lab = $L['tool_labels'][$t]; ?>
        <li data-tool="<?= h($t) ?>">
          <span class="handle" title="Drag">&#8942;&#8942;</span>
          <div>
            <input type="hidden" name="tools_order[]" value="<?= h($t) ?>">
            <strong><?= h($toolNames[$t]) ?></strong>
            <div class="row3">
              <label>Title <input type="text" name="tool_labels[<?= h($t) ?>][title]" maxlength="<?= LAYOUT_TITLE_MAX ?>" value="<?= h($lab['title']) ?>" placeholder="<?= h(LAYOUT_TOOL_DEFAULTS[$t]['title']) ?>"></label>
              <label style="grid-column: span 2">Subtitle <input type="text" name="tool_labels[<?= h($t) ?>][subtitle]" maxlength="<?= LAYOUT_SUBTITLE_MAX ?>" value="<?= h($lab['subtitle']) ?>" placeholder="<?= h(LAYOUT_TOOL_DEFAULTS[$t]['subtitle']) ?>"></label>
            </div>
          </div>
          <div class="moves">
            <button class="btn btn-sm" type="button" data-move="-1" aria-label="Move up">&uarr;</button>
            <button class="btn btn-sm" type="button" data-move="1" aria-label="Move down">&darr;</button>
          </div>
        </li>
      <?php endforeach; ?>
    </ol>
  </div>

  <div class="row">
    <button class="btn btn-primary" type="submit">Save layout</button>
    <button class="btn btn-danger" type="submit" form="resetForm" data-confirm="Reset the whole layout to the defaults?">Reset to defaults</button>
  </div>
</form>

<div class="ls-preview-col">
  <div class="card center">
    <h2>Live preview</h2>
    <div class="os" id="osPreview" style="--os-accent:<?= h($accent) ?>;--os-accent2:<?= h($skin['primary'] !== $accent ? $skin['primary'] : '#A78BFA') ?>;--os-bg:<?= h($bg) ?>;--os-card:<?= h($skin['card']) ?>;--os-text2:<?= h($skin['text2']) ?>">
      <div class="os-bg"></div>
      <div class="os-screen">
        <div class="os-greet" id="osGreet">Good morning 👋<b><?= h($mentor['app_name']) ?></b></div>
        <div class="os-card os-hero">
          <div class="os-orbit"></div>
          <div class="os-hero-label" id="osHeroLabel"></div>
          <div class="os-hero-name"><?= h($channel) ?></div>
          <div class="os-hero-sub">Live signals · tap to follow</div>
        </div>
        <div class="os-tools" id="osTools"></div>
      </div>
      <div class="os-dock"><span class="on"></span><span></span><span></span><span></span><span></span></div>
    </div>
    <p class="muted small mt">An approximation of the app's home screen with your current skin and colours.</p>
  </div>
</div>
</div>
<form method="post" id="resetForm" class="hidden"><?= csrf_field() ?><input type="hidden" name="action" value="reset"></form>

<script>
(function () {
  'use strict';
  var form = document.getElementById('layoutForm');
  var os = document.getElementById('osPreview');
  var list = document.getElementById('toolsList');
  var fonts = <?= json_encode($fontCss) ?>;
  var defaults = <?= json_encode(LAYOUT_TOOL_DEFAULTS) ?>;
  var icons = <?= json_encode($toolIcons) ?>;

  function val(name) {
    var el = form.querySelector('input[name="' + name + '"]:checked');
    return el ? el.value : '';
  }

  function render() {
    os.dataset.template = val('home_template');
    os.dataset.bg = val('background');
    os.dataset.card = val('card_style');
    os.dataset.corner = val('corner');
    os.dataset.icon = val('icon_style');
    os.dataset.motion = val('motion');
    os.dataset.dock = val('dock');
    os.style.setProperty('--os-font', fonts[val('font')] || fonts.system);
    document.getElementById('osGreet').style.display = form.querySelector('input[name=show_greeting]').checked ? '' : 'none';
    var label = form.querySelector('input[name=hero_label]').value;
    var hl = document.getElementById('osHeroLabel');
    hl.textContent = label;
    hl.style.display = label ? '' : 'none';

    var tools = document.getElementById('osTools');
    tools.textContent = '';
    list.querySelectorAll('li').forEach(function (li) {
      var t = li.getAttribute('data-tool');
      var title = li.querySelector('input[name="tool_labels[' + t + '][title]"]').value || defaults[t].title;
      var sub = li.querySelector('input[name="tool_labels[' + t + '][subtitle]"]').value || defaults[t].subtitle;
      var card = document.createElement('div');
      card.className = 'os-card os-tool';
      var chip = document.createElement('div');
      chip.className = 'chip';
      chip.textContent = icons[t];
      var txt = document.createElement('div');
      var tt = document.createElement('div');
      tt.className = 't';
      tt.textContent = title;
      var ss = document.createElement('div');
      ss.className = 's';
      ss.textContent = sub;
      txt.appendChild(tt);
      txt.appendChild(ss);
      card.appendChild(chip);
      card.appendChild(txt);
      tools.appendChild(card);
    });
  }

  // Up / down buttons
  list.addEventListener('click', function (e) {
    var b = e.target.closest('[data-move]');
    if (!b) return;
    var li = b.closest('li');
    if (b.getAttribute('data-move') === '-1' && li.previousElementSibling) list.insertBefore(li, li.previousElementSibling);
    if (b.getAttribute('data-move') === '1' && li.nextElementSibling) list.insertBefore(li.nextElementSibling, li);
    render();
  });

  // Drag to reorder (only from the handle, so the text inputs stay selectable)
  var dragged = null;
  list.addEventListener('mousedown', function (e) {
    var li = e.target.closest('li');
    if (li) li.draggable = !!e.target.closest('.handle');
  });
  list.addEventListener('dragstart', function (e) {
    dragged = e.target.closest('li');
    if (dragged) { dragged.classList.add('dragging'); e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', ''); }
  });
  list.addEventListener('dragend', function () {
    if (dragged) { dragged.classList.remove('dragging'); dragged.draggable = false; }
    dragged = null;
    render();
  });
  list.addEventListener('dragover', function (e) {
    if (!dragged) return;
    e.preventDefault();
    var over = e.target.closest('li');
    if (!over || over === dragged) return;
    var r = over.getBoundingClientRect();
    list.insertBefore(dragged, (e.clientY - r.top) > r.height / 2 ? over.nextElementSibling : over);
  });

  form.addEventListener('input', render);
  form.addEventListener('change', render);
  render();
})();
</script>
<?php
admin_footer();
