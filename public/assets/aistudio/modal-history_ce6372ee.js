// modal-history.js
// Handles the browser/system back button:
// - If any modal is open, closes the top-most modal.
// - If no modal is open but we're not on the dashboard, switch to the dashboard.
// - If we're already on the dashboard with no modal open, allow default browser back (leave app).

(function () {
  'use strict';

  const modalStack = [];                    // IDs of currently-open, tracked modals
  const IGNORED_MODAL_IDS = ['setupModal']; // Modals that do NOT respond to back button
  let currentTab = 'dashboard';
  let suppressingPopstate = false;          // Set when we call history.back() ourselves

  function isModal(el) {
    return el.classList.contains('modal-overlay') ||
           el.classList.contains('modal-backdrop');
  }

  function isVisible(el) {
    return !el.classList.contains('hidden') && el.style.display !== 'none';
  }

  function closeModalElement(el) {
    el.classList.add('hidden');
    if (el.classList.contains('modal-backdrop')) {
      el.style.display = 'none';
    }
  }

  // Push a guard state so the next back press is intercepted by us.
  function pushGuard() {
    history.pushState({ appGuard: true }, '');
  }

  // Watch for modals being shown/hidden.
  function observeModals() {
    const observer = new MutationObserver((mutations) => {
      for (const mutation of mutations) {
        if (mutation.type !== 'attributes' || mutation.attributeName !== 'class') continue;
        const el = mutation.target;
        if (!isModal(el)) continue;
        if (IGNORED_MODAL_IDS.includes(el.id)) continue;

        const isNowOpen = isVisible(el);
        const wasOpen = modalStack.includes(el.id);

        if (isNowOpen && !wasOpen) {
          // Modal just opened -> push guard for back-button handling
          modalStack.push(el.id);
          pushGuard();
        } else if (!isNowOpen && wasOpen) {
          // Modal was closed via its own UI (X, Cancel, Save...) -> consume the guard
          const idx = modalStack.indexOf(el.id);
          if (idx > -1) modalStack.splice(idx, 1);
          suppressingPopstate = true;
          history.back();
        }
      }
    });

    observer.observe(document.body, {
      attributes: true,
      attributeFilter: ['class'],
      subtree: true
    });
  }

  // Return the original (un-wrapped) switchTab if we've already hooked it.
  function getOriginalSwitchTab() {
    const st = window.switchTab;
    if (st && st.__original) return st.__original;
    return st;
  }

  // Wrap switchTab so we can push a guard when entering a non-dashboard tab.
  function hookSwitchTab() {
    const st = window.switchTab;
    if (typeof st !== 'function') return false;
    if (st.__wrapped) return true;

    const original = st;
    const wrapped = function (target) {
      const prevTab = currentTab;
      const result = original.apply(this, arguments);
      if (target === prevTab) return result;
      currentTab = target;
      if (target !== 'dashboard' && prevTab === 'dashboard') {
        // Entering a non-dashboard tab from dashboard -> push one guard
        pushGuard();
      }
      return result;
    };
    wrapped.__wrapped = true;
    wrapped.__original = original;
    window.switchTab = wrapped;
    return true;
  }

  function handlePopstate() {
    // Ignore popstate events we triggered ourselves (e.g. modal closed via UI)
    if (suppressingPopstate) {
      suppressingPopstate = false;
      return;
    }

    // 1) If a modal is open -> close it
    if (modalStack.length > 0) {
      const topId = modalStack[modalStack.length - 1];
      const el = document.getElementById(topId);
      if (el) closeModalElement(el);
      modalStack.pop();
      return;
    }

    // 2) If we're not on the dashboard -> switch to it
    const dashboardView = document.getElementById('view-dashboard');
    const onDashboard = dashboardView && dashboardView.classList.contains('active');
    if (!onDashboard) {
      const original = getOriginalSwitchTab();
      if (typeof original === 'function') {
        original('dashboard');
        currentTab = 'dashboard';
      }
      return;
    }

    // 3) Already on dashboard with no modal -> allow default browser back
    //    (user can leave the app / go to previous browser page).
  }

  function init() {
    observeModals();

    // Try to hook switchTab now, and retry in case app.js hasn't loaded yet.
    if (!hookSwitchTab()) {
      let attempts = 0;
      const timer = setInterval(() => {
        if (hookSwitchTab() || ++attempts > 40) clearInterval(timer);
      }, 50);
    }

    window.addEventListener('popstate', handlePopstate);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();