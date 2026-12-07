(() => {
  'use strict';

  const toggle = document.querySelector('[aria-controls="dashboard-nav"]');
  if (toggle) {
    const nav = document.getElementById('dashboard-nav');
    const main = document.getElementById('dashboard-content');
    const scrim = document.querySelector('.admin-scrim');
    const mobile = window.matchMedia('(max-width: 900px)');

    const setMenu = open => {
      document.body.classList.toggle('nav-open', open);
      toggle.setAttribute('aria-expanded', String(open));
      main.inert = open;
      if (open) (nav.querySelector('[aria-current="page"]') || nav.querySelector('a'))?.focus();
    };

    const closeMenu = () => {
      setMenu(false);
      if (mobile.matches) toggle.focus();
    };

    toggle.addEventListener('click', () => {
      setMenu(toggle.getAttribute('aria-expanded') === 'false');
    });
    scrim.addEventListener('click', closeMenu);
    mobile.addEventListener('change', () => setMenu(false));
    document.addEventListener('keydown', event => {
      if (event.key === 'Escape' && toggle.getAttribute('aria-expanded') === 'true') closeMenu();
    });
  }

  const eftLink = document.querySelector('[data-eft-notices]');
  if (eftLink) {
    const counts = document.querySelectorAll('[data-eft-count]');
    const summary = document.querySelector('[data-eft-summary]');
    const refreshList = document.querySelector('[data-eft-refresh]');
    let checking = false;

    const checkTransfers = async () => {
      if (checking || document.hidden) return;
      checking = true;
      try {
        const response = await fetch(eftLink.dataset.eftNotices, {cache: 'no-store'});
        if (!response.ok || response.redirected) return;
        const {purchases, proofs, summary: message} = await response.json();
        if (!Number.isInteger(purchases) || !Number.isInteger(proofs) || typeof message !== 'string') return;
        const total = purchases + proofs;
        const countLabel = total > 99 ? '99+' : String(total);
        for (const count of counts) {
          count.hidden = total === 0;
          if (count.textContent !== countLabel) count.textContent = countLabel;
        }
        eftLink.setAttribute('aria-label', total ? 'Bank transfers, ' + message : 'Bank transfers');
        if (toggle) toggle.setAttribute('aria-label', total ? 'Dashboard menu, ' + message : 'Dashboard menu');
        if (summary && summary.textContent !== message) summary.textContent = message;
        if (refreshList) refreshList.hidden = total === 0;
      } catch {
        // Keep the last known counts when the connection drops.
      } finally {
        checking = false;
      }
    };

    window.setInterval(checkTransfers, 10000);
    document.addEventListener('visibilitychange', checkTransfers);
    document.addEventListener('eft-proof-viewed', checkTransfers);
    window.addEventListener('focus', checkTransfers);
  }

  const main = document.getElementById('dashboard-content');
  main.addEventListener('invalid', event => {
    const editor = event.target.closest('.admin-editor');
    if (editor) editor.open = true;
  }, true);

  document.querySelectorAll('.admin-main .table-wrap').forEach((wrapper, index) => {
    const table = wrapper.querySelector('table');
    if (!table) return;
    const heading = wrapper.closest('.card')?.querySelector('h2') || main.querySelector('h1');
    const hint = document.createElement('p');
    hint.className = 'admin-table-hint';
    hint.id = 'dashboard-table-hint-' + (index + 1);
    hint.textContent = 'Scroll sideways for more columns.';
    wrapper.before(hint);

    const update = () => {
      const overflows = wrapper.scrollWidth > wrapper.clientWidth + 1;
      hint.hidden = !overflows;
      if (overflows) {
        wrapper.tabIndex = 0;
        wrapper.setAttribute('role', 'region');
        wrapper.setAttribute('aria-label', heading.textContent.trim() + ' table');
        wrapper.setAttribute('aria-describedby', hint.id);
      } else {
        wrapper.removeAttribute('tabindex');
        wrapper.removeAttribute('role');
        wrapper.removeAttribute('aria-label');
        wrapper.removeAttribute('aria-describedby');
      }
    };

    update();
    const observer = new ResizeObserver(update);
    observer.observe(wrapper);
    observer.observe(table);
  });
})();
