(() => {
  'use strict';

  const form = document.querySelector('[data-scan-tiers]');
  if (!form) return;
  const tiers = JSON.parse(form.dataset.scanTiers);
  const maxCents = Number(form.dataset.scanMax);
  const custom = form.querySelector('[data-custom-scans]');
  const quantity = form.elements.custom_scans;
  const total = form.querySelector('[data-scan-total]');
  const rate = form.querySelector('[data-scan-rate]');
  const payButtons = form.querySelectorAll('button[name="method"]');
  const money = new Intl.NumberFormat('en-GB', {minimumFractionDigits: 2, maximumFractionDigits: 2});
  const rand = amount => 'R' + money.format(amount).replaceAll(',', ' ');

  function quote(scans) {
    let next = {scans: 0, cents: 0};
    let previous;
    for (const tier of tiers) {
      previous = next;
      next = tier;
      if (scans <= next.scans) break;
    }
    const width = next.scans - previous.scans;
    const rise = next.cents - previous.cents;
    return previous.cents + Math.floor(((scans - previous.scans) * rise + Math.floor(width / 2)) / width);
  }

  function update() {
    const isCustom = form.elements.bundle.value === 'custom';
    custom.hidden = !isCustom;
    quantity.disabled = !isCustom;
    quantity.required = isCustom;
    let allowCheckout = true;

    if (isCustom) {
      const scans = quantity.valueAsNumber;
      const minimum = Number(quantity.min);
      const valid = Number.isInteger(scans) && scans >= minimum;
      const cents = valid && scans <= 2147483647 ? quote(scans) : Infinity;
      allowCheckout = valid && cents <= maxCents;
      total.value = allowCheckout ? rand(cents / 100) : '—';
      if (!valid) {
        rate.textContent = 'Enter at least ' + minimum + ' whole scans.';
      } else {
        rate.textContent = allowCheckout ? rand(cents / 100 / scans) + ' per scan' : 'Contact support for this quantity.';
      }
    }
    for (const button of payButtons) {
      button.disabled = !allowCheckout;
    }
  }

  form.addEventListener('change', update);
  quantity.addEventListener('input', update);
  update();
})();
