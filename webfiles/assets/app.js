/* MentorApp — small progressive enhancements (no dependencies). */
(function () {
  'use strict';

  var siteMenu = document.querySelector('.site-nav-menu');
  if (siteMenu) {
    document.addEventListener('click', function (e) {
      if (siteMenu.open && (!siteMenu.contains(e.target) || e.target.closest('a'))) {
        siteMenu.open = false;
      }
    });
    siteMenu.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && siteMenu.open) {
        e.preventDefault();
        siteMenu.open = false;
        siteMenu.querySelector('summary').focus();
      }
    });
  }

  var passwordToggle = document.querySelector('[data-password-toggle]');
  if (passwordToggle) {
    var passwordField = document.getElementById(passwordToggle.getAttribute('aria-controls'));
    passwordToggle.hidden = false;
    passwordToggle.addEventListener('click', function () {
      var showPassword = passwordField.type === 'password';
      passwordField.type = showPassword ? 'text' : 'password';
      passwordToggle.textContent = showPassword ? 'Hide' : 'Show';
      passwordToggle.setAttribute('aria-label', showPassword ? 'Hide password' : 'Show password');
    });
  }

  // Confirm dialogs: <button data-confirm="Are you sure?">
  document.addEventListener('click', function (e) {
    var el = e.target.closest ? e.target.closest('[data-confirm]') : null;
    if (el && !window.confirm(el.getAttribute('data-confirm'))) {
      e.preventDefault();
      e.stopPropagation();
    }
  }, true);

  // Copy buttons: <button data-copy="text">
  document.addEventListener('click', function (e) {
    var el = e.target.closest ? e.target.closest('[data-copy]') : null;
    if (!el) return;
    var text = el.getAttribute('data-copy');
    var done = function () {
      var old = el.textContent;
      el.textContent = 'Copied';
      setTimeout(function () { el.textContent = old; }, 1500);
    };
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done, function () {});
    } else {
      var ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand('copy'); done(); } catch (err) {}
      document.body.removeChild(ta);
    }
  });

  // Billing: live total for quantity x unit price  <input data-unit="150" data-total="elementId">
  document.querySelectorAll('input[data-unit][data-total]').forEach(function (input) {
    var out = document.getElementById(input.getAttribute('data-total'));
    var unit = parseFloat(input.getAttribute('data-unit')) || 0;
    var upd = function () {
      var q = parseInt(input.value, 10) || 0;
      if (out) out.textContent = 'R' + (q * unit).toFixed(2);
    };
    input.addEventListener('input', upd);
    upd();
  });

  // Redeem codes: pool cost = codes x scans x uses
  var cost = document.getElementById('codeCost');
  if (cost) {
    var f = cost.closest('form');
    var calc = function () {
      var n = function (name) { var el = f.querySelector('input[name=' + name + ']'); return el ? (parseInt(el.value, 10) || 0) : 0; };
      cost.textContent = (n('count') * n('scans') * n('max_uses')).toLocaleString();
    };
    f.addEventListener('input', calc);
    calc();
  }

  // Branding live preview
  var form = document.getElementById('brandForm');
  var preview = document.getElementById('preview');
  if (form && preview) {
    var update = function () {
      var skin = form.querySelector('input[name=skin]:checked');
      var accentOn = form.querySelector('input[name=use_accent]');
      var bgOn = form.querySelector('input[name=use_background]');
      var accent = form.querySelector('input[name=accent_color]').value;
      var bg = form.querySelector('input[name=background_color]').value;
      if (skin) {
        preview.style.setProperty('--p-accent', accentOn && accentOn.checked ? accent : skin.getAttribute('data-primary'));
        preview.style.setProperty('--p-bg', bgOn && bgOn.checked ? bg : skin.getAttribute('data-bg'));
        preview.style.setProperty('--p-card', skin.getAttribute('data-card'));
        preview.style.setProperty('--p-text2', skin.getAttribute('data-text2'));
      }
      form.querySelectorAll('[data-preview]').forEach(function (input) {
        var out = preview.querySelector('[data-out=' + input.getAttribute('data-preview') + ']');
        if (out) out.textContent = input.value;
      });
    };
    form.addEventListener('input', update);
    form.addEventListener('change', update);
    var logo = form.querySelector('input[name=logo]');
    if (logo) {
      logo.addEventListener('change', function () {
        if (!logo.files || !logo.files[0]) return;
        var img = preview.querySelector('.phone-logo');
        var url = URL.createObjectURL(logo.files[0]);
        if (img && img.tagName === 'IMG') { img.src = url; }
        else if (img) {
          var n = document.createElement('img');
          n.className = 'phone-logo';
          n.src = url;
          img.parentNode.replaceChild(n, img);
        }
      });
    }
    update();
  }
})();
