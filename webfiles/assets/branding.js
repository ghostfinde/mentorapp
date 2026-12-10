(function () {
  'use strict';

  const form = document.querySelector('#brandForm');
  if (!form) return;

  const fields = form.elements;
  const phone = form.querySelector('[data-brand-phone]');
  const editor = form.querySelector('#branding-editor');
  const editorTitle = form.querySelector('#branding-editor-title');
  const panels = [...form.querySelectorAll('[data-brand-field]')];
  const layoutPanels = [...form.querySelectorAll('[data-layout-panel]')];
  const editButtons = [...form.querySelectorAll('[data-brand-edit], [data-layout-edit]')];
  const tabs = [...form.querySelectorAll('[data-customize-tab]')];
  const shortcuts = [...form.querySelectorAll('[data-customize-guide]')];
  const toolRows = [...form.querySelectorAll('[data-layout-tool]')];
  const appearanceNav = form.querySelector('[data-layout-appearance]');
  const allTools = form.querySelector('[data-layout-all-tools]');
  const resetLayout = form.querySelector('[data-layout-reset]');
  const screens = [...form.querySelectorAll('[data-brand-screen]')];
  const previews = [...form.querySelectorAll('[data-brand-preview]')];
  const actions = form.querySelector('.branding-actions');
  const designPicker = form.querySelector('[data-design-picker]');
  const designChoices = [...designPicker.querySelectorAll('[data-design-choice]')];
  const designStatus = designPicker.querySelector('[data-design-status]');
  const editorActions = form.querySelector('[data-editor-actions]');
  const designActions = form.querySelector('[data-design-actions]');
  const mobile = matchMedia('(max-width: 760px)');
  const next = form.querySelector('[data-brand-next]');
  const save = form.querySelector('[type=submit]');
  const error = form.querySelector('[data-brand-error]');
  const status = form.querySelector('[data-brand-status]');
  const splashImage = phone.querySelector('[data-brand-splash]');
  const skinLabel = form.querySelector('[data-selected-skin]');
  const colourControls = [...form.querySelectorAll('[data-colour-control]')].map(row => {
    const key = row.dataset.colourControl;
    return {
      panel: row.dataset.brandField,
      skinKey: key === 'accent' ? 'primary' : 'background',
      picker: fields[key + '_color'],
      custom: fields['use_' + key],
      hex: row.querySelector('[data-colour-hex]'),
      reset: row.querySelector('[data-colour-reset]'),
      error: row.querySelector('[data-colour-error]')
    };
  });
  const selectedSkin = () => form.querySelector('[name=skin]:checked').dataset;
  const smartPalette = JSON.parse(form.dataset.smartPalette);
  const activePalette = () => fields.design.value === 'smart' ? smartPalette : selectedSkin();
  const guide = ['identity', 'colours', 'style', 'splash'];
  const titles = {
    identity: 'Name & logo',
    name: 'App name',
    logo: 'Logo',
    colours: 'Colours',
    header: 'Header & background',
    accent: 'Buttons & accents',
    style: 'App style',
    splash: 'Splash screen'
  };
  const layoutTitles = {
    template: 'Home layout', content: 'Home content', background: 'Background', centre: 'Centre image', cards: 'Cards & corners',
    font: 'Font', icons: 'Icons', motion: 'Motion', tools: 'Tools', dock: 'Dock'
  };
  const appearance = ['background', 'centre', 'cards', 'font', 'icons', 'motion'];
  const brandGroup = item => panels.find(panel => panel.dataset.brandField === item)?.dataset.brandGroup || item;
  const layoutGroup = item => item === 'template' || item === 'content' ? 'home'
    : appearance.includes(item) ? 'appearance'
    : item.startsWith('tool-') ? 'tools' : item;
  const setupKey = 'mentorapp.branding.setup.' + form.dataset.mentor;
  let setup = true;
  try { setup = localStorage.getItem(setupKey) !== 'complete'; } catch (_) {}

  let saved = JSON.parse(form.querySelector('[data-brand-saved]').textContent);
  const activeItem = {branding: 'identity', layout: 'template'};
  let activeTab = form.dataset.activeTab;
  let screen = 'home';
  let savedDesign = designPicker.dataset.savedDesign;
  let saving = false;
  const uploads = { logo: '', splash: '', background_image: '', centre_image: '' };
  const centreImage = phone.querySelector('[data-brand-centre]');
  const smartBackgroundHelp = form.querySelector('[data-smart-background-help]');
  const skinPresets = form.querySelector('.branding-skin-presets');
  const imageOptions = ['background_image', 'centre_image'];

  function makePanelVisible() {
    if (!mobile.matches) return;
    const viewport = window.visualViewport;
    const bottom = viewport ? viewport.offsetTop + viewport.height : window.innerHeight;
    const headerBottom = document.querySelector('.admin-top').getBoundingClientRect().bottom;
    const focused = document.activeElement;
    const field = editor.contains(focused) ? focused : editorTitle;
    const fieldBounds = field.getBoundingClientRect();
    const actionsBottom = actions.getBoundingClientRect().bottom + 10;
    const extra = actionsBottom - bottom;
    if (extra > 0) {
      const amount = Math.min(extra, fieldBounds.top - Math.max(headerBottom, viewport?.offsetTop || 0) - 8);
      if (amount > 0) window.scrollBy(0, amount);
    }
  }


  function moveDesignActions() {
    const target = mobile.matches && !designPicker.hidden ? designActions : editorActions;
    if (actions.parentElement !== target) target.append(actions, status);
  }

  function revealDesignChoices() {
    if (!mobile.matches) return;
    const bottom = window.visualViewport?.height ?? window.innerHeight;
    const extra = designPicker.getBoundingClientRect().bottom + 8 - bottom;
    if (extra > 0) window.scrollBy(0, extra);
  }

  function editTarget(button) {
    if (activeTab === 'layout' && button.dataset.layoutEdit) return button.dataset.layoutEdit;
    return button.dataset.brandEdit || button.dataset.layoutEdit;
  }

  function showScreen(view) {
    screen = view;
    previews.forEach(preview => {
      preview.hidden = preview.dataset.brandPreview !== (view === 'splash' ? 'splash' : 'home');
    });
    phone.querySelectorAll('[data-layout-channel-state]').forEach(state => {
      state.hidden = state.dataset.layoutChannelState !== (view === 'channel' ? 'channel' : 'welcome');
    });
    screens.forEach(button => button.setAttribute('aria-pressed', String(button.dataset.brandScreen === view)));
  }

  function activate(item, reveal = true) {
    const tool = item.startsWith('tool-') ? item.slice(5) : '';
    const layoutPanel = tool ? 'tools' : item;
    const editingLayout = Object.hasOwn(layoutTitles, layoutPanel);
    activeTab = editingLayout ? 'layout' : 'branding';
    activeItem[activeTab] = item;
    fields.editor_tab.value = activeTab;

    const url = new URL(location.href);
    if (editingLayout) url.searchParams.set('tab', 'layout');
    else url.searchParams.delete('tab');
    if (['background', 'centre', 'style'].includes(item)) url.searchParams.set('panel', item);
    else url.searchParams.delete('panel');
    if (url.href !== location.href) history.replaceState(null, '', url);

    if (item === 'splash') showScreen('splash');
    else if (screen === 'splash' && item !== 'style') showScreen('home');

    const group = editingLayout ? layoutGroup(item) : brandGroup(item);
    const row = toolRows.find(candidate => candidate.dataset.layoutTool === tool);
    editorTitle.textContent = editingLayout
      ? row?.querySelector('.layout-tool-select').textContent || layoutTitles[layoutPanel]
      : titles[item];

    tabs.forEach(tab => tab.setAttribute('aria-current', tab.dataset.customizeTab === activeTab ? 'page' : 'false'));
    shortcuts.forEach(guide => { guide.hidden = guide.dataset.customizeGuide !== activeTab; });
    panels.forEach(panel => {
      const group = panel.dataset.brandGroup;
      panel.hidden = editingLayout || (panel.dataset.brandField !== item && group !== item && !(item === 'style' && group === 'colours'));
    });
    layoutPanels.forEach(panel => { panel.hidden = !editingLayout || panel.dataset.layoutPanel !== layoutPanel; });
    appearanceNav.hidden = !editingLayout || group !== 'appearance';
    allTools.hidden = !tool;
    for (const toolRow of toolRows) {
      toolRow.hidden = Boolean(tool && row !== toolRow);
      toolRow.querySelector('[data-layout-tool-fields]').hidden = row !== toolRow;
    }

    for (const button of editButtons) {
      const key = editTarget(button);
      const pressed = button.dataset.layoutGroup
        ? editingLayout && button.dataset.layoutGroup === group
        : button.closest('[data-customize-guide=branding]')
          ? !editingLayout && key === group
          : key === item || (!editingLayout && brandGroup(key) === item);
      button.setAttribute('aria-pressed', String(pressed));
      if (button.dataset.brandLabel) {
        button.setAttribute('aria-label', editingLayout && button.dataset.layoutLabel || button.dataset.brandLabel);
      }
    }
    next.hidden = editingLayout || !setup || group === 'splash';
    resetLayout.hidden = !editingLayout;
    designPicker.hidden = item !== 'style';
    moveDesignActions();
    if (reveal) requestAnimationFrame(item === 'style' ? revealDesignChoices : makePanelVisible);
  }

  function assetUrl(key) {
    return uploads[key] || (fields['remove_' + key].checked ? '' : saved[key + '_url'] || '');
  }

  function imageSource(image, url) {
    if (image.getAttribute('src') === url) return;
    if (url) image.setAttribute('src', url);
    else image.removeAttribute('src');
  }

  function parseHex(value) {
    const digits = value.trim().replace(/^#/, '');
    if (/^[0-9a-f]{6}$/i.test(digits)) return '#' + digits.toUpperCase();
    if (/^[0-9a-f]{3}$/i.test(digits)) return '#' + [...digits].map(digit => digit.repeat(2)).join('').toUpperCase();
    return '';
  }

  function setHexValidity(control, valid) {
    control.error.hidden = valid;
    control.hex.setAttribute('aria-invalid', String(!valid));
  }

  function syncColour(control, value) {
    control.picker.value = value;
    control.hex.value = value.toUpperCase();
    setHexValidity(control, true);
  }

  function buttonInk(accent) {
    const channels = parseHex(accent).slice(1).match(/../g);
    if (!channels) return '#fff';
    const [red, green, blue] = channels.map(channel => {
      const value = parseInt(channel, 16) / 255;
      return value <= .04045 ? value / 12.92 : ((value + .055) / 1.055) ** 2.4;
    });
    const luminance = .2126 * red + .7152 * green + .0722 * blue;
    return luminance > .1833 ? '#000' : '#fff';
  }

  function render() {
    const design = fields.design.value;
    const smart = design === 'smart';
    const skin = activePalette();
    const customBackground = fields.use_background.checked;
    const selectedBackground = fields.background_color.value;
    const background = !customBackground ? skin.background : smart
      ? 'color-mix(in srgb, ' + skin.background + ' 78%, ' + selectedBackground + ')'
      : selectedBackground;
    skinPresets.hidden = smart;
    smartBackgroundHelp.hidden = !smart;
    for (const control of colourControls) {
      control.reset.textContent = smart ? 'Use Smart colour' : 'Use skin colour';
      if (!control.custom.checked && control.error.hidden) syncColour(control, skin[control.skinKey]);
    }
    skinLabel.textContent = skin.name;
    const accent = fields.use_accent.checked ? fields.accent_color.value : skin.primary;
    phone.style.setProperty('--phone-accent', accent);
    phone.style.setProperty('--phone-accent-ink', buttonInk(accent));
    phone.style.setProperty('--phone-bg', background);
    phone.style.setProperty('--phone-card', fields.use_background.checked ? 'color-mix(in srgb, ' + background + ' 93%, white)' : skin.card);
    phone.style.setProperty('--phone-text', skin.text);
    phone.toggleAttribute('data-custom-background', fields.use_background.checked);

    phone.dataset.design = design;
    designPicker.style.setProperty('--thumbnail-accent', phone.style.getPropertyValue('--phone-accent'));
    designPicker.style.setProperty('--thumbnail-bg', background);
    const designName = key => designChoices.find(choice => choice.dataset.designChoice === key)?.lastElementChild.textContent || 'Original layout';
    designChoices.forEach(choice => choice.toggleAttribute('data-design-saved', choice.dataset.designChoice === savedDesign));
    const summary = 'Saved · ' + designName(savedDesign) + (design !== savedDesign ? '  /  Previewing · ' + designName(design) : '');
    if (summary !== designStatus.textContent) designStatus.textContent = summary;

    const name = fields.app_name.value.trim() || 'MentorApp';
    phone.querySelectorAll('[data-brand-name]').forEach(element => { element.textContent = name; });
    phone.querySelector('[data-brand-tagline]').textContent = fields.tagline.value || 'Learn. Scan. Trade with your mentor.';
    const welcomeTagline = phone.querySelector('[data-design-tagline]');
    if (welcomeTagline) {
      welcomeTagline.textContent = fields.tagline.value;
      welcomeTagline.hidden = !fields.tagline.value.trim();
    }
    const logo = assetUrl('logo') || form.dataset.logoPlaceholder;
    phone.querySelectorAll('[data-brand-logo]').forEach(image => imageSource(image, logo));
    const splash = assetUrl('splash');
    imageSource(splashImage, splash);
    splashImage.hidden = !splash || (splashImage.complete && splashImage.naturalWidth === 0);

    const photo = assetUrl('background_image');
    if (photo && fields.background.value === 'image') {
      phone.style.setProperty('--layout-photo', 'url(' + JSON.stringify(photo) + ')');
    } else {
      phone.style.removeProperty('--layout-photo');
    }
    imageSource(centreImage, assetUrl('centre_image') || centreImage.dataset.fallback);
    for (const key of imageOptions) {
      form.querySelector('[data-brand-current=' + key + ']').hidden = !saved[key + '_url'] && !uploads[key];
    }
  }

  function changeUpload(key) {
    if (uploads[key]) URL.revokeObjectURL(uploads[key]);
    const file = fields[key].files[0];
    uploads[key] = file ? URL.createObjectURL(file) : '';
    if (file) fields['remove_' + key].checked = false;
  }

  function showError(message, field) {
    error.textContent = message;
    error.hidden = false;
    status.textContent = '';
    if (!field) return;
    activate(({background_image: 'background', centre_image: 'centre'})[field] || field);
    const input = field === 'name' ? fields.app_name : fields[field];
    input.focus({preventScroll: true});
    makePanelVisible();
  }

  centreImage.addEventListener('error', () => imageSource(centreImage, centreImage.dataset.fallback));
  splashImage.addEventListener('load', () => { splashImage.hidden = false; });
  splashImage.addEventListener('error', () => { splashImage.hidden = true; });
  editButtons.forEach(button => button.addEventListener('click', () => activate(editTarget(button))));
  tabs.forEach(tab => tab.addEventListener('click', event => {
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    activate(activeItem[tab.dataset.customizeTab], false);
  }));
  screens.forEach(button => button.addEventListener('click', () => {
    const view = button.dataset.brandScreen;
    const choosingDesign = activeTab === 'branding' && activeItem.branding === 'style';
    if (view === 'splash' && !choosingDesign) {
      activate('splash', false);
      return;
    }
    if (screen === 'splash' && !choosingDesign) activate('identity', false);
    showScreen(view);
  }));

  next.addEventListener('click', () => {
    const index = guide.indexOf(brandGroup(activeItem.branding));
    activate(guide[index + 1]);
    editorTitle.setAttribute('tabindex', '-1');
    editorTitle.focus({preventScroll: true});
  });

  for (const control of colourControls) {
    control.reset.addEventListener('click', () => {
      control.custom.checked = false;
      syncColour(control, activePalette()[control.skinKey]);
      form.dispatchEvent(new Event('input', {bubbles: true}));
    });
    control.hex.addEventListener('blur', () => {
      const value = parseHex(control.hex.value);
      if (value) syncColour(control, value);
      else setHexValidity(control, false);
    });
  }

  form.addEventListener('input', event => {
    const field = event.target;
    if (field.type === 'file') return;
    const colour = colourControls.find(control => field === control.picker || field === control.hex);
    if (colour) {
      if (field === colour.hex) {
        const hex = parseHex(field.value);
        if (!hex) return;
        colour.picker.value = hex;
        setHexValidity(colour, true);
      } else {
        syncColour(colour, field.value);
      }
      colour.custom.checked = true;
    }
    if (field.name?.startsWith('remove_')) {
      const key = field.name.slice(7);
      if (field.checked && fields[key].value) {
        fields[key].value = '';
        changeUpload(key);
      }
      if (key === 'background_image' && field.checked && fields.background.value === 'image') {
        fields.background.value = 'landscape';
      }
    }
    if (field.name === 'hero_label' && screens.some(button => button.dataset.brandScreen === 'channel')) showScreen('channel');
    error.hidden = true;
    status.textContent = 'Unsaved changes';
    render();
  });
  form.addEventListener('change', event => {
    if (event.target.type !== 'file') return;
    const key = event.target.name;
    changeUpload(key);
    if (key === 'background_image') {
      if (event.target.files.length) fields.background.value = 'image';
      form.dispatchEvent(new Event('input', {bubbles: true}));
      return;
    }
    status.textContent = 'Unsaved changes';
    render();
  });
  form.addEventListener('focusin', event => {
    if (editor.contains(event.target)) requestAnimationFrame(makePanelVisible);
  });
  mobile.addEventListener('change', moveDesignActions);
  window.visualViewport?.addEventListener('resize', () => {
    if (editor.contains(document.activeElement)) requestAnimationFrame(makePanelVisible);
  });

  form.addEventListener('submit', async event => {
    event.preventDefault();
    if (saving) return;
    if (!fields.app_name.value.trim()) {
      showError('Enter an app name.', 'name');
      return;
    }
    const invalidColour = colourControls.find(control => !parseHex(control.hex.value));
    if (invalidColour) {
      activate(activeTab === 'branding' && activeItem.branding === 'style' ? 'style' : invalidColour.panel);
      setHexValidity(invalidColour, false);
      invalidColour.hex.focus();
      makePanelVisible();
      return;
    }
    if (fields.background.value === 'image' && !assetUrl('background_image')) {
      showError('Choose a background image or select another background.', 'background_image');
      return;
    }
    const submission = new FormData(form);
    saving = true;
    form.inert = true;
    save.textContent = 'Saving…';
    error.hidden = true;
    let failure;
    try {
      const response = await fetch(form.getAttribute('action'), { method: 'POST', body: submission, headers: { Accept: 'application/json' } });
      const result = await response.json();
      if (!response.ok || !result.saved) {
        failure = result;
      } else {
        saved = result.brand;
        savedDesign = result.design || '';
        fields.app_name.value = saved.app_name;
        fields.tagline.value = saved.tagline || '';
        for (const key of Object.keys(uploads)) {
          fields[key].value = '';
          changeUpload(key);
          fields['remove_' + key].checked = false;
          form.querySelector('[data-brand-current=' + key + ']').hidden = !saved[key + '_url'];
        }
        setup = false;
        try { localStorage.setItem(setupKey, 'complete'); } catch (_) {}
        next.hidden = true;
        fields.background.value = result.background;
        form.dispatchEvent(new Event('input', {bubbles: true}));
        status.textContent = 'App settings saved.';
      }
    } catch (_) {
      failure = {};
    } finally {
      form.inert = false;
      saving = false;
      save.textContent = 'Save changes';
    }
    if (failure) showError(failure.error || 'We couldn’t save your app settings. Your draft is still here. Please try again.', failure.field);
    if (!failure?.field) save.focus({preventScroll: true});
  });

  form.noValidate = true;
  form.querySelectorAll('[data-brand-enhanced]').forEach(element => { element.hidden = false; });
  form.querySelectorAll('[data-colour-fallback]').forEach(element => { element.hidden = true; });
  activate(form.dataset.initialField || activeItem[activeTab], false);
  render();
})();
