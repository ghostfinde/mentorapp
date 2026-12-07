(() => {
  'use strict';

  let opened = null;

  document.addEventListener('toggle', event => {
    const actions = event.target;
    if (!actions.matches?.('.record-more')) return;
    if (!actions.open) {
      if (opened === actions) opened = null;
      return;
    }

    if (opened && opened !== actions) opened.open = false;
    opened = actions;
    actions.removeAttribute('data-opens-up');

    const menu = actions.querySelector('.record-menu').getBoundingClientRect();
    const button = actions.querySelector('summary').getBoundingClientRect();
    if (menu.bottom > window.innerHeight && button.top > menu.height + 8) {
      actions.setAttribute('data-opens-up', '');
    }
  }, true);

  const dismissOutside = event => {
    if (opened && !opened.contains(event.target)) opened.open = false;
  };
  document.addEventListener('click', dismissOutside);
  document.addEventListener('focusin', dismissOutside);

  document.addEventListener('keydown', event => {
    if (event.key !== 'Escape' || !opened) return;
    event.preventDefault();
    opened.open = false;
    opened.querySelector('summary').focus();
  });
})();
