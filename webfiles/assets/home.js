/* Homepage demo. Preview changes and sample interactions stay in this page. */
(function () {
  'use strict';

  const preview = document.querySelector('[data-home-preview]');
  if (!preview) return;

  const nameInput = preview.querySelector('#preview-name');
  const names = preview.querySelectorAll('[data-academy-name]');
  const initials = preview.querySelectorAll('[data-academy-initials]');
  const scannerToggle = preview.querySelector('[role="switch"]');
  const scanner = preview.querySelector('#preview-scanner');

  nameInput.addEventListener('input', function () {
    const name = nameInput.value.trim() || nameInput.defaultValue;
    const monogram = name.split(/\s+/u).slice(0, 2)
      .map(function (part) { return Array.from(part)[0]; }).join('').toUpperCase();
    names.forEach(function (node) { node.textContent = name; });
    initials.forEach(function (node) { node.textContent = monogram; });
  });

  preview.querySelectorAll('[name="preview-colour"]').forEach(function (swatch) {
    swatch.addEventListener('change', function () {
      if (swatch.checked) preview.style.setProperty('--preview-brand', swatch.value);
    });
  });

  scannerToggle.addEventListener('change', function () {
    scanner.hidden = !scannerToggle.checked;
  });

  const tabs = Array.from(preview.querySelectorAll('[role="tab"]'));
  function selectTab(selectedTab) {
    tabs.forEach(function (tab) {
      const selected = tab === selectedTab;
      tab.setAttribute('aria-selected', String(selected));
      tab.tabIndex = selected ? 0 : -1;
      document.getElementById(tab.getAttribute('aria-controls')).hidden = !selected;
    });
  }

  tabs.forEach(function (tab, index) {
    tab.addEventListener('click', function () { selectTab(tab); });
    tab.addEventListener('keydown', function (event) {
      const targetIndexes = {
        ArrowRight: (index + 1) % tabs.length,
        ArrowLeft: (index + tabs.length - 1) % tabs.length,
        Home: 0,
        End: tabs.length - 1
      };
      if (!Object.hasOwn(targetIndexes, event.key)) return;
      event.preventDefault();
      const next = tabs[targetIndexes[event.key]];
      selectTab(next);
      next.focus();
    });
  });

  let activeDialog = null;
  let launcher = null;
  preview.addEventListener('click', function (event) {
    const trigger = event.target.closest('[data-demo-open]');
    if (trigger) {
      const next = document.getElementById(trigger.dataset.demoOpen);
      if (activeDialog) activeDialog.close();
      else launcher = trigger;
      activeDialog = next;
      next.showModal();
    } else if (activeDialog && event.target.closest('[data-demo-close]')) {
      activeDialog.close();
    }
  });

  preview.querySelectorAll('dialog').forEach(function (dialog) {
    dialog.addEventListener('click', function (event) {
      if (event.target === dialog) dialog.close();
    });
    dialog.addEventListener('close', function () {
      if (dialog !== activeDialog || dialog.open) return;
      activeDialog = null;
      launcher.focus();
      launcher = null;
    });
  });

  const licenceForm = preview.querySelector('#preview-licence-form');
  const licenceKey = preview.querySelector('#preview-licence-key');
  const licenceError = preview.querySelector('#preview-licence-error');
  licenceKey.addEventListener('input', function () {
    licenceError.hidden = true;
    licenceKey.removeAttribute('aria-invalid');
  });
  licenceForm.addEventListener('submit', function (event) {
    event.preventDefault();
    if (licenceKey.value.trim().toUpperCase() !== 'MENTOR-DEMO-26') {
      licenceError.hidden = false;
      licenceKey.setAttribute('aria-invalid', 'true');
      licenceKey.focus();
      return;
    }
    const status = preview.querySelector('#demo-licence-status');
    status.textContent = 'Demo licence active';
    status.classList.add('is-active');
    licenceForm.reset();
    activeDialog.close();
  });

  const invitation = preview.querySelector('#preview-invitation');
  const copyStatus = preview.querySelector('.preview-copy-status');
  preview.querySelector('[data-demo-copy]').addEventListener('click', async function () {
    const name = invitation.querySelector('[data-academy-name]').textContent;
    const message = invitation.querySelector('p').textContent;
    try {
      await navigator.clipboard.writeText(name + '\n' + message);
      copyStatus.textContent = 'Sample invite copied.';
    } catch (error) {
      copyStatus.textContent = 'Select the invitation text to copy it.';
    }
  });
  preview.querySelector('#demo-share').addEventListener('close', function () {
    copyStatus.textContent = '';
  });
}());

/* Coordinate the walkthrough controls and the mobile reading position. */
(function () {
  'use strict';

  const section = document.querySelector('[data-how-section]');
  if (!section) return;

  const header = document.querySelector('.site-top');
  const layout = section.querySelector('.how-layout');
  const preview = section.querySelector('.how-preview');
  const picker = section.querySelector('.how-step-picker');
  const choices = Array.from(picker.querySelectorAll('input'));
  const steps = section.querySelectorAll('[data-how-step]');
  const panels = section.querySelectorAll('[data-how-panel]');
  const status = section.querySelector('[data-how-preview-status]');
  const mobile = window.matchMedia('(max-width: 760px)');
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');

  let activeIndex = -1;
  let readingIndex = 0;
  let pinTop = 0;
  let pinned = false;
  let previewVisible = false;
  let frame = 0;

  function playAction(restart = false) {
    if (!previewVisible || reducedMotion.matches) return;

    const panel = panels[activeIndex];
    if (restart) {
      panel.classList.remove('is-playing');
      // Flush the removed animation so reselecting the same step replays it.
      panel.getBoundingClientRect();
    }
    panel.classList.add('is-playing');
  }

  function selectStep(index) {
    if (index === activeIndex) return;

    activeIndex = index;
    choices.forEach(function (choice, position) {
      const selected = position === index;
      choice.checked = selected;
      steps[position].toggleAttribute('data-active', selected);
      panels[position].hidden = !selected;
      if (!selected) panels[position].classList.remove('is-playing');
    });
    const label = choices[index].nextElementSibling.textContent.trim();
    status.textContent = 'Step ' + (index + 1) + ' of ' + choices.length + ' · ' + label;
    playAction();
  }

  function syncReadingStep() {
    frame = 0;
    if (!pinned) return;

    const bounds = layout.getBoundingClientRect();
    if (bounds.top > pinTop || bounds.bottom <= pinTop) return;

    const readingLine = Math.min(window.innerHeight - 1, preview.getBoundingClientRect().bottom + 14);
    let index = 0;
    steps.forEach(function (step, position) {
      if (step.getBoundingClientRect().top <= readingLine) index = position;
    });

    // A manual choice holds until natural scrolling crosses another step.
    if (index === readingIndex) return;
    readingIndex = index;
    selectStep(index);
  }

  function scheduleReadingSync() {
    if (pinned && !frame) frame = requestAnimationFrame(syncReadingStep);
  }

  function sizePin() {
    pinTop = (header ? header.offsetHeight : 0) + 6;
    preview.style.setProperty('--how-pin-top', pinTop + 'px');

    // Leave enough room to read a step beneath the preview, even at large text sizes.
    const fits = mobile.matches && window.innerHeight - pinTop - preview.offsetHeight >= 180;
    if (fits === pinned) return;

    pinned = fits;
    readingIndex = 0;
    preview.toggleAttribute('data-pinned', pinned);
    scheduleReadingSync();
  }

  picker.addEventListener('change', function (event) {
    selectStep(Number(event.target.value));
  });
  picker.addEventListener('click', function (event) {
    if (event.target.type === 'radio' && Number(event.target.value) === activeIndex) playAction(true);
  });

  picker.hidden = false;
  layout.setAttribute('data-how-ready', '');
  selectStep(0);
  sizePin();

  new IntersectionObserver(function ([entry]) {
    const wasVisible = previewVisible;
    previewVisible = entry.isIntersecting;
    if (previewVisible && !wasVisible) playAction();
  }, { threshold: .25 }).observe(preview);

  const sizes = new ResizeObserver(sizePin);
  if (header) sizes.observe(header);
  sizes.observe(preview);
  window.addEventListener('scroll', scheduleReadingSync, { passive: true });
  window.addEventListener('resize', function () {
    sizePin();
    scheduleReadingSync();
  });
}());

/* Enhance the public application while keeping its native POST fallback. */
(function () {
  'use strict';

  const section = document.querySelector('[data-mentor-application]');
  const form = section?.querySelector('[data-application-form]');
  if (!form) return;

  const steps = Array.from(form.querySelectorAll('[data-application-step]'));
  const stepNumber = form.querySelector('[data-application-step-number]');
  const back = form.querySelector('[data-application-back]');
  const next = form.querySelector('[data-application-continue]');
  const submit = form.querySelector('[data-application-submit]');
  const status = section.querySelector('[data-application-announcement]');
  const confirmation = section.querySelector('[data-application-success]');
  const formError = form.querySelector('[data-application-form-error]');
  const header = document.querySelector('.site-top');
  const controls = form.querySelectorAll('button, input:not([type="hidden"]), textarea');
  const fields = new Map();
  form.querySelectorAll('[data-application-field-error]').forEach(function (error) {
    const name = error.dataset.applicationFieldError;
    fields.set(name, { input: form.elements.namedItem(name), error: error });
  });

  const requiredMessages = {
    name: 'Enter your name.',
    email: 'Enter a valid email address.',
    consent: 'Please agree to be contacted about your application.'
  };
  const retryMessage = 'We couldn’t send your application. Your answers are still here. Please try again.';
  let activeStep = 0;
  let sending = false;

  function focusInView(element) {
    element.focus({ preventScroll: true });
    const bounds = element.getBoundingClientRect();
    if (bounds.top < (header?.getBoundingClientRect().bottom ?? 0) + 8 || bounds.bottom > window.innerHeight - 8) {
      element.scrollIntoView({ block: 'start' });
    }
  }

  function showStep(index, focusHeading = true) {
    activeStep = index;
    steps.forEach(function (step, position) { step.hidden = position !== index; });
    const heading = steps[index].querySelector('.application-step-heading');
    heading.append(stepNumber);
    stepNumber.textContent = 'Step ' + (index + 1) + ' of ' + steps.length;
    back.hidden = index === 0;
    next.hidden = index === steps.length - 1;
    submit.hidden = !next.hidden;

    if (focusHeading) focusInView(heading.querySelector('h3'));
  }

  function setFieldError(name, message) {
    const field = fields.get(name);
    field.error.textContent = message;
    field.error.hidden = message === '';
    if (message) field.input.setAttribute('aria-invalid', 'true');
    else field.input.removeAttribute('aria-invalid');
  }

  function setFormError(message) {
    formError.textContent = message;
    formError.hidden = message === '';
  }

  function validateStep() {
    let firstInvalid = null;
    fields.forEach(function (field, name) {
      if (!steps[activeStep].contains(field.input)) return;
      const invalid = !field.input.validity.valid || (name === 'name' && !field.input.value.trim());
      setFieldError(name, invalid ? requiredMessages[name] : '');
      if (invalid && !firstInvalid) firstInvalid = field.input;
    });

    if (firstInvalid) focusInView(firstInvalid);
    return firstInvalid === null;
  }

  function setSending(value) {
    sending = value;
    controls.forEach(function (control) { control.disabled = value; });
    form.setAttribute('aria-busy', String(value));
    submit.textContent = value ? 'Sending application…' : 'Send application';
    status.textContent = value ? 'Sending application…' : '';
  }

  fields.forEach(function (field, name) {
    field.input.addEventListener('input', function () { setFieldError(name, ''); });
  });

  function advance() {
    if (!sending && validateStep()) showStep(activeStep + 1);
  }

  next.addEventListener('click', advance);
  back.addEventListener('click', function () {
    if (!sending) showStep(activeStep - 1);
  });

  form.addEventListener('submit', async function (event) {
    event.preventDefault();
    if (sending) return;
    if (activeStep < steps.length - 1) {
      advance();
      return;
    }
    if (!validateStep()) return;

    setFormError('');
    const data = new FormData(form);
    let focusTarget = formError;
    setSending(true);

    try {
      const response = await fetch(form.action, {
        method: 'POST',
        headers: { Accept: 'application/json' },
        body: data
      });
      const result = await response.json();
      if (typeof result.csrf === 'string') form.elements.namedItem('csrf').value = result.csrf;

      if (response.ok && result.sent === true) {
        form.hidden = true;
        confirmation.hidden = false;
        focusTarget = confirmation;
      } else {
        let invalidField = null;
        fields.forEach(function (field, name) {
          const message = result.errors?.[name];
          if (typeof message !== 'string' || !message) return;
          setFieldError(name, message);
          if (!invalidField) invalidField = field.input;
        });

        if (invalidField) {
          showStep(steps.findIndex(function (step) { return step.contains(invalidField); }), false);
          focusTarget = invalidField;
        } else {
          setFormError(typeof result.errors?.form === 'string' ? result.errors.form : retryMessage);
        }
      }
    } catch (error) {
      setFormError(retryMessage);
    } finally {
      setSending(false);
      focusInView(focusTarget);
    }
  });

  form.noValidate = true;
  stepNumber.hidden = false;
  showStep(Number(form.dataset.startStep) - 1, false);
  const invalid = form.querySelector('[aria-invalid="true"]');
  if (invalid || !formError.hidden) focusInView(invalid || formError);
}());
