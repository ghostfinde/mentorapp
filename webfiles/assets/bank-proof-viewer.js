(() => {
  'use strict';

  const dialog = document.getElementById('eft-proof');
  if (!dialog?.showModal) return;

  const stage = dialog.querySelector('[data-proof-stage]');
  const reference = dialog.querySelector('[data-proof-reference]');
  const review = dialog.querySelector('[data-proof-review]');
  const openLink = dialog.querySelector('[data-proof-open]');
  const downloadLink = dialog.querySelector('[data-proof-download]');
  let opener = null;

  function show(trigger) {
    const inlineUrl = new URL(trigger.href);
    const downloadUrl = new URL(inlineUrl);
    downloadUrl.searchParams.delete('view');
    reference.textContent = trigger.dataset.proofReference;
    openLink.href = inlineUrl.href;
    downloadLink.href = downloadUrl.href;

    const reviewUrl = trigger.dataset.proofReviewUrl;
    review.hidden = !reviewUrl;
    if (reviewUrl) review.href = reviewUrl;
    else review.removeAttribute('href');

    const pdf = trigger.dataset.proofMime === 'application/pdf';
    const preview = document.createElement(pdf ? 'iframe' : 'img');
    if (pdf) preview.title = 'Proof of payment PDF';
    else preview.alt = 'Proof of payment uploaded for this transfer';
    preview.addEventListener('load', () => {
      if (dialog.open && stage.contains(preview)) {
        document.dispatchEvent(new Event('eft-proof-viewed'));
      }
    }, {once: true});

    opener = trigger;
    dialog.showModal();
    stage.replaceChildren(preview);
    preview.src = inlineUrl.href;
    stage.scrollTop = 0;
  }

  const openers = document.querySelectorAll('[data-open-proof]');
  for (const trigger of openers) {
    trigger.setAttribute('aria-haspopup', 'dialog');
    trigger.addEventListener('click', event => {
      if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
      event.preventDefault();
      show(trigger);
    });
  }

  dialog.addEventListener('close', () => {
    if (dialog.open) return;
    stage.replaceChildren();
    opener?.focus({preventScroll: true});
    opener = null;
    if (location.hash === '#eft-proof') history.replaceState(null, '', location.pathname + location.search);
  });

  if (location.hash === '#eft-proof' && openers.length === 1) show(openers[0]);
})();
