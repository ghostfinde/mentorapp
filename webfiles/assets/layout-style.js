(function () {
  'use strict';

  const form = document.querySelector('#brandForm');
  if (!form) return;

  const home = form.querySelector('#brand-home');
  const toolList = form.querySelector('#toolsList');
  const previewGrid = home.querySelector('[data-layout-preview-grid]');
  const previewCards = new Map([...previewGrid.children].map(card => [card.dataset.previewTool, card]));
  const toolRows = new Map([...toolList.children].map(row => [row.dataset.layoutTool, row]));
  const scroll = home.querySelector('.branding-phone-scroll');
  const sections = new Map([...scroll.children].map(section => [section.dataset.homeSection, section]));
  const legacyTemplate = form.querySelector('[data-legacy-template]');
  const toolsTitle = home.querySelector('[data-design-tools-title]');
  const scanShortcut = home.querySelector('[data-welcome-shortcut]');
  const layoutOrders = {
    welcome: ['channel', 'tools', 'quick', 'updates', 'featured', 'connect'],
    dashboard: ['tools', 'channel', 'quick', 'updates', 'connect'],
    library: ['featured', 'tools', 'channel', 'quick', 'updates', 'connect'],
    community: ['updates', 'tools', 'channel', 'quick', 'featured', 'connect'],
    studio: ['tools', 'channel', 'quick', 'updates', 'featured', 'connect'],
    smart: ['centre', 'tools', 'updates', 'featured', 'quick', 'connect']
  };
  const dock = home.querySelector('[data-dock]');
  const greeting = home.querySelector('[data-layout-greeting]');
  const heroLabel = home.querySelector('[data-layout-hero-label]');
  const defaults = JSON.parse(form.querySelector('[data-layout-defaults]').textContent);
  const fields = form.elements;
  let dragged = null;

  function arrangeHome() {
    const design = fields.design.value;
    const order = layoutOrders[design] || (home.dataset.template === 'focus'
      ? ['tools', 'channel', 'connect'] : ['channel', 'tools', 'connect']);
    const channel = sections.get('channel');
    const centre = sections.get('centre');
    const smart = design === 'smart';
    if (smart && channel.parentElement !== centre) centre.append(channel);
    const target = ['brand', ...order].map(key => sections.get(key)).filter(Boolean);
    const tail = [...sections.values()].filter(section => !target.includes(section) && !(smart && section === channel));
    const next = [...target, ...tail];
    if (next.some((section, index) => scroll.children[index] !== section)) scroll.append(...next);
    channel.hidden = channel.dataset.signalChannel === 'false' && design !== 'welcome';
    for (const key of ['centre', 'quick', 'featured', 'updates']) {
      const section = sections.get(key);
      if (section) section.hidden = !design || !order.includes(key);
    }
    if (scanShortcut) scanShortcut.hidden = design !== 'welcome';
    const shortcuts = sections.get('quick');
    if (shortcuts && !shortcuts.querySelector('span:not([hidden])')) shortcuts.hidden = true;
    sections.get('tools').hidden = previewCards.size === 0;
    legacyTemplate.hidden = Boolean(design);
    toolsTitle.textContent = design === 'studio' ? 'Explore your tools' : design ? 'Tools' : 'Your tools';

    const oldDesign = home.dataset.design;
    home.dataset.design = design;
    if (oldDesign !== design) scroll.scrollTop = 0;
    const motion = matchMedia('(prefers-reduced-motion: no-preference)').matches && fields.motion.value === 'full';
    if (motion && oldDesign !== design && !home.hidden) {
      scroll.getAnimations().forEach(animation => animation.cancel());
      scroll.animate([{opacity: .82, transform: 'translateY(3px)'}, {opacity: 1, transform: 'none'}], {duration: 170, easing: 'ease-out'});
    }
  }

  function render() {
    home.dataset.template = fields.home_template.value;
    home.dataset.background = fields.background.value;
    home.dataset.card = fields.card_style.value;
    home.dataset.corner = fields.corner.value;
    home.dataset.font = fields.font.value;
    home.dataset.icon = fields.icon_style.value;
    home.dataset.motion = fields.motion.value;
    dock.dataset.dock = fields.dock.value;
    greeting.hidden = !fields.show_greeting.checked;
    if (heroLabel) {
      heroLabel.textContent = fields.hero_label.value.trim();
      heroLabel.hidden = !heroLabel.textContent;
    }
    arrangeHome();
    const orderedCards = [];
    const rows = [...toolList.children];
    for (const [index, row] of rows.entries()) {
      row.querySelector('[data-move="-1"]').disabled = !row.previousElementSibling;
      row.querySelector('[data-move="1"]').disabled = !row.nextElementSibling;
      const card = previewCards.get(row.dataset.layoutTool);
      if (!card) continue;
      const neighbour = rows[index % 2 === 0 ? index + 1 : index - 1];
      card.toggleAttribute('data-layout-wide', !previewCards.has(neighbour?.dataset.layoutTool));
      const label = card.querySelector('[data-layout-title]');
      const subtitle = card.querySelector('[data-layout-subtitle]');
      label.textContent = row.querySelector('[data-layout-tool-title]').value.trim() || label.dataset.default;
      const customSubtitle = row.querySelector('[data-layout-tool-subtitle]').value.trim();
      subtitle.textContent = customSubtitle || subtitle.dataset.default;
      subtitle.toggleAttribute('data-custom', customSubtitle !== '');
      orderedCards.push(card);
    }
    if (orderedCards.some((card, index) => previewGrid.children[index] !== card)) previewGrid.append(...orderedCards);
  }

  function changed() {
    form.dispatchEvent(new Event('input', {bubbles: true}));
  }

  toolList.addEventListener('click', event => {
    const button = event.target.closest('[data-move]');
    if (!button) return;
    const row = button.closest('li');
    if (button.dataset.move === '-1' && row.previousElementSibling) row.previousElementSibling.before(row);
    if (button.dataset.move === '1' && row.nextElementSibling) row.nextElementSibling.after(row);
    changed();
    if (button.disabled) row.querySelector('[data-move]:not(:disabled)')?.focus({preventScroll: true});
    else button.focus({preventScroll: true});
  });
  toolList.addEventListener('dragstart', event => {
    if (!event.target.closest('.layout-tool-handle')) return;
    dragged = event.target.closest('li');
    dragged.classList.add('dragging');
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData('text/plain', dragged.dataset.layoutTool);
  });
  toolList.addEventListener('dragover', event => {
    const row = event.target.closest('li');
    if (!dragged || !row || row === dragged) return;
    event.preventDefault();
    const rect = row.getBoundingClientRect();
    if (event.clientY < rect.top + rect.height / 2) row.before(dragged);
    else row.after(dragged);
    render();
  });
  toolList.addEventListener('dragend', () => {
    if (!dragged) return;
    dragged.classList.remove('dragging');
    dragged = null;
    changed();
  });

  form.querySelector('[data-layout-reset]').addEventListener('click', () => {
    for (const [name, value] of Object.entries(defaults)) {
      if (typeof value === 'string') fields[name].value = value;
    }
    fields.show_greeting.checked = defaults.show_greeting;
    for (const key of defaults.tools_order) {
      const row = toolRows.get(key);
      row.querySelector('[data-layout-tool-title]').value = defaults.tool_labels[key].title;
      row.querySelector('[data-layout-tool-subtitle]').value = defaults.tool_labels[key].subtitle;
      toolList.append(row);
    }
    changed();
  });

  form.addEventListener('input', render);
  render();
})();
