(() => {
  'use strict';

  const form = document.querySelector('#signalForm');
  if (!form) return;

  const steps = [...form.querySelectorAll('[data-trade-step]')];
  const progress = form.querySelector('.trade-progress');
  const back = form.querySelector('[data-trade-back]');
  const next = form.querySelector('[data-trade-next]');
  const send = form.querySelector('button[type="submit"]');
  const note = form.querySelector('#tradeSendNote');
  const fields = form.elements;
  const reviewStep = steps.length - 1;
  let activeStep = 0;

  function renderReview() {
    const channel = fields.product_id.selectedOptions[0];
    const preview = {
      symbol: fields.symbol.value,
      type: fields.type.value,
      channel: channel.textContent.trim(),
      price: fields.price.value,
      lots: fields.lots.value,
      sl: fields.sl.valueAsNumber > 0 ? fields.sl.value : '—',
      tp: fields.tp.valueAsNumber > 0 ? fields.tp.value : '—',
      comment: fields.comment.value.trim()
    };

    for (const [name, value] of Object.entries(preview)) {
      form.querySelector(`[data-trade-review="${name}"]`).textContent = value;
    }
    form.querySelector('[data-trade-review="type"]').className = preview.type === 'BUY' ? 'badge ok' : 'badge bad';
    form.querySelector('[data-trade-comment]').hidden = !preview.comment;
    note.querySelector('[data-trade-lots-note]').hidden = !channel.hasAttribute('data-student-lots');
  }

  function showStep(step, moveFocus = true) {
    activeStep = step;
    const reviewing = step === reviewStep;
    steps.forEach((panel, index) => {
      panel.hidden = index !== step;
      const marker = progress.children[index];
      marker.classList.toggle('is-complete', index < step);
      if (index === step) marker.setAttribute('aria-current', 'step');
      else marker.removeAttribute('aria-current');
    });
    back.hidden = step === 0;
    next.hidden = reviewing;
    next.textContent = step === 0 ? 'Continue' : 'Review trade';
    send.hidden = note.hidden = !reviewing;
    if (reviewing) renderReview();
    if (moveFocus) steps[step].querySelector('h2').focus();
  }

  function validateStep(step) {
    if (step === 0) {
      fields.symbol.value = fields.symbol.value.replace(/[^A-Za-z0-9._#-]/g, '').toUpperCase();
    }
    if (step === 1) {
      const entry = fields.price.valueAsNumber;
      const buy = fields.type.value === 'BUY';
      const stopLoss = fields.sl.valueAsNumber;
      const takeProfit = fields.tp.valueAsNumber;
      fields.price.setCustomValidity(entry === 0 ? 'Enter an entry price above 0.' : '');
      fields.sl.setCustomValidity(stopLoss > 0 && (buy ? stopLoss >= entry : stopLoss <= entry)
        ? `Enter a stop loss ${buy ? 'below' : 'above'} the entry price.` : '');
      fields.tp.setCustomValidity(takeProfit > 0 && (buy ? takeProfit <= entry : takeProfit >= entry)
        ? `Enter a take profit ${buy ? 'above' : 'below'} the entry price.` : '');
    }

    const invalid = [...steps[step].querySelectorAll('input, select')].find(field => !field.validity.valid);
    if (!invalid) return true;
    if (step !== activeStep) showStep(step);
    invalid.reportValidity();
    return false;
  }

  function advance() {
    if (validateStep(activeStep)) showStep(activeStep + 1);
  }

  back.addEventListener('click', () => showStep(activeStep - 1));
  next.addEventListener('click', advance);
  form.addEventListener('submit', event => {
    if (activeStep < reviewStep) {
      event.preventDefault();
      advance();
      return;
    }

    for (let step = 0; step < reviewStep; step++) {
      if (validateStep(step)) continue;
      event.preventDefault();
      return;
    }
    const channel = fields.product_id.selectedOptions[0].textContent.trim();
    if (send.disabled || !window.confirm(`Send ${fields.type.value} ${fields.symbol.value} to ${channel}?`)) {
      event.preventDefault();
      return;
    }
    send.disabled = true;
    send.textContent = 'Sending trade…';
  });

  window.addEventListener('pageshow', event => {
    if (event.persisted) {
      send.disabled = false;
      send.textContent = 'Send trade';
    }
  });

  form.noValidate = true;
  send.removeAttribute('data-confirm');
  progress.hidden = false;
  showStep(0, false);
})();
