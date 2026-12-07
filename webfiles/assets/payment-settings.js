(() => {
  'use strict';

  const form = document.querySelector('[data-payment-settings]');
  const notice = form.querySelector('[data-payment-draft-notice]');
  const key = 'mentorapp-payment-settings-' + form.dataset.paymentSettings;
  const fields = [...form.querySelectorAll('input:not([type="hidden"])')];
  const version = form.elements.settings_version.value;
  let storage;

  const remember = () => {
    try {
      const values = Object.fromEntries(fields.map(field => [
        field.name, field.type === 'checkbox' ? field.checked : field.value,
      ]));
      storage.setItem(key, JSON.stringify({version, values}));
      notice.textContent = 'Draft kept in this tab. Save payment settings to publish your changes.';
      notice.hidden = false;
    } catch {
      // A storage restriction should never prevent saving the form.
    }
  };

  try {
    storage = window.sessionStorage;
    if (form.dataset.paymentSaved === '1') storage.removeItem(key);
    const draft = JSON.parse(storage.getItem(key));
    if (draft?.version === version && draft.values) {
      for (const field of fields) {
        const value = draft.values[field.name];
        if (field.type === 'checkbox' && typeof value === 'boolean') field.checked = value;
        if (field.type !== 'checkbox' && typeof value === 'string') field.value = value;
      }
      notice.textContent = 'Your draft was restored. Save payment settings to publish your changes.';
      notice.hidden = false;
    }
    form.addEventListener('input', remember);
    form.addEventListener('change', remember);
    form.addEventListener('submit', remember);
  } catch {
    // The form remains usable when browser storage is unavailable.
  }
})();
