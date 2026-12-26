// Utility functions

const APP_VERSION = '4.0.2';

/**
 * Escape HTML special characters to prevent XSS
 */
function escapeHtml(unsafe) {
  if (unsafe === null || unsafe === undefined) return '';
  return String(unsafe)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#039;');
}

/**
 * Show toast notification
 * info/success = 3s, warn/error = 5s
 */
function showToast(message, type = 'info') {
  const durations = { success: 3000, info: 3000, warn: 5000, error: 5000 };
  const duration = durations[type] || 3000;

  // Remove ALL existing toasts
  document.querySelectorAll('.toast-notification').forEach(el => el.remove());

  const toast = document.createElement('div');
  toast.className = `toast-notification ${type}`;
  toast.textContent = message;
  document.body.appendChild(toast);

  setTimeout(() => {
    toast.classList.add('show');
    setTimeout(() => {
      toast.classList.remove('show');
      setTimeout(() => toast.remove(), 300);
    }, duration);
  }, 10);
}

/* ============================================================
 * MODAL DIALOG SYSTEM
 * ============================================================ */

function _ensureDialogRoot() {
  let root = document.getElementById('appDialogRoot');
  if (!root) {
    root = document.createElement('div');
    root.id = 'appDialogRoot';
    document.body.appendChild(root);
  }
  return root;
}

function _buildDialog({ title, bodyHtml, buttons }) {
  const root = _ensureDialogRoot();
  const overlay = document.createElement('div');
  overlay.className = 'app-dialog-overlay';
  overlay.innerHTML = `
    <div class="app-dialog" role="dialog" aria-modal="true">
      <div class="app-dialog-header">
        <h3 class="app-dialog-title">${escapeHtml(title || '')}</h3>
      </div>
      <div class="app-dialog-body">${bodyHtml}</div>
      <div class="app-dialog-footer"></div>
    </div>
  `;

  const footer = overlay.querySelector('.app-dialog-footer');
  buttons.forEach(btn => {
    const b = document.createElement('button');
    b.className = 'app-dialog-btn ' + (btn.className || '');
    b.textContent = btn.label;
    b.addEventListener('click', () => {
      const input = overlay.querySelector('.app-dialog-input');
      const value = input ? input.value : undefined;
      btn.onClick(value);
    });
    footer.appendChild(b);
  });

  root.appendChild(overlay);
  return overlay;
}

function _closeDialog(overlay) {
  if (overlay && overlay.parentNode) overlay.parentNode.removeChild(overlay);
}

function appAlert(message, options = {}) {
  return new Promise(resolve => {
    const { title = 'Notice', okText = 'OK' } = options;
    const bodyHtml = `<p class="app-dialog-message">${escapeHtml(message).replace(/\n/g, '<br>')}</p>`;
    let overlay;
    const buttons = [{
      label: okText,
      className: 'app-dialog-btn-primary',
      onClick: () => { _closeDialog(overlay); resolve(); }
    }];
    overlay = _buildDialog({ title, bodyHtml, buttons });
  });
}

function appConfirm(message, options = {}) {
  return new Promise(resolve => {
    const {
      title = 'Confirm',
      confirmText = 'Confirm',
      cancelText = 'Cancel',
      danger = false
    } = options;

    const bodyHtml = `<p class="app-dialog-message">${escapeHtml(message).replace(/\n/g, '<br>')}</p>`;

    let overlay;
    const buttons = [
      {
        label: cancelText,
        className: 'app-dialog-btn-secondary',
        onClick: () => { _closeDialog(overlay); resolve(false); }
      },
      {
        label: confirmText,
        className: danger ? 'app-dialog-btn-danger' : 'app-dialog-btn-primary',
        onClick: () => { _closeDialog(overlay); resolve(true); }
      }
    ];

    overlay = _buildDialog({ title, bodyHtml, buttons });
  });
}

function appPrompt(message, options = {}) {
  return new Promise(resolve => {
    const {
      title = 'Input',
      placeholder = '',
      defaultValue = '',
      confirmText = 'OK',
      cancelText = 'Cancel',
      inputType = 'text'
    } = options;

    const bodyHtml = `
      <p class="app-dialog-message">${escapeHtml(message).replace(/\n/g, '<br>')}</p>
      <input class="app-dialog-input" type="${escapeHtml(inputType)}"
             placeholder="${escapeHtml(placeholder)}"
             value="${escapeHtml(defaultValue)}">
    `;

    let overlay;
    const buttons = [
      {
        label: cancelText,
        className: 'app-dialog-btn-secondary',
        onClick: () => { _closeDialog(overlay); resolve(null); }
      },
      {
        label: confirmText,
        className: 'app-dialog-btn-primary',
        onClick: (value) => { _closeDialog(overlay); resolve(value); }
      }
    ];

    overlay = _buildDialog({ title, bodyHtml, buttons });

    setTimeout(() => {
      const inp = overlay.querySelector('.app-dialog-input');
      if (!inp) return;
      inp.focus();
      inp.select();
      inp.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
          e.preventDefault();
          _closeDialog(overlay);
          resolve(inp.value);
        } else if (e.key === 'Escape') {
          e.preventDefault();
          _closeDialog(overlay);
          resolve(null);
        }
      });
    }, 50);
  });
}

function appChoice(message, choices, options = {}) {
  return new Promise(resolve => {
    const { title = 'Choose', cancelText = null } = options;

    const bodyHtml = `<p class="app-dialog-message">${escapeHtml(message).replace(/\n/g, '<br>')}</p>`;

    let overlay;
    const buttons = choices.map(c => ({
      label: c.label,
      className: c.style === 'danger' ? 'app-dialog-btn-danger'
                : c.style === 'primary' ? 'app-dialog-btn-primary'
                : 'app-dialog-btn-secondary',
      onClick: () => { _closeDialog(overlay); resolve(c.value); }
    }));

    if (cancelText) {
      buttons.push({
        label: cancelText,
        className: 'app-dialog-btn-secondary',
        onClick: () => { _closeDialog(overlay); resolve(null); }
      });
    }

    overlay = _buildDialog({ title, bodyHtml, buttons });
  });
}

/* ============================================================
 * SKELETONS / LOADING
 * ============================================================ */

function showSkeleton(container, variant = 'list', count = 4) {
  if (!container) return;
  if (container.querySelector('.skeleton-wrapper')) return;

  const sk = document.createElement('div');
  sk.className = 'skeleton-wrapper';

  if (variant === 'list') {
    let html = '';
    for (let i = 0; i < count; i++) {
      html += `
        <div class="skeleton-row">
          <div class="skeleton-avatar"></div>
          <div class="skeleton-lines">
            <div class="skeleton-line skeleton-line-lg"></div>
            <div class="skeleton-line skeleton-line-sm"></div>
          </div>
        </div>`;
    }
    sk.innerHTML = html;
  } else if (variant === 'cards') {
    let html = '';
    for (let i = 0; i < count; i++) html += `<div class="skeleton-card"></div>`;
    sk.innerHTML = html;
  } else if (variant === 'chart') {
    sk.innerHTML = `<div class="skeleton-chart"></div>`;
  } else if (variant === 'table') {
    let html = '<div class="skeleton-table">';
    for (let i = 0; i < count; i++) {
      html += `
        <div class="skeleton-tr">
          <div class="skeleton-td skeleton-td-lg"></div>
          <div class="skeleton-td"></div>
          <div class="skeleton-td skeleton-td-sm"></div>
        </div>`;
    }
    html += '</div>';
    sk.innerHTML = html;
  } else if (variant === 'profile') {
    sk.innerHTML = `
      <div class="skeleton-profile">
        <div class="skeleton-avatar-lg"></div>
        <div class="skeleton-line skeleton-line-md"></div>
        <div class="skeleton-line skeleton-line-sm"></div>
      </div>
      <div class="skeleton-card"></div>
      <div class="skeleton-card"></div>
      <div class="skeleton-card"></div>`;
  }

  container.appendChild(sk);
}

function hideSkeleton(container) {
  if (!container) return;
  const sk = container.querySelector('.skeleton-wrapper');
  if (sk) sk.remove();
}

function showLoading() {
  let overlay = document.getElementById('globalLoadingOverlay');
  if (overlay) return;
  overlay = document.createElement('div');
  overlay.id = 'globalLoadingOverlay';
  overlay.innerHTML = `
    <div class="loading-pill">
      <div class="loading-dot"></div>
      <div class="loading-dot"></div>
      <div class="loading-dot"></div>
    </div>
  `;
  document.body.appendChild(overlay);
}

function hideLoading() {
  const overlay = document.getElementById('globalLoadingOverlay');
  if (overlay) overlay.remove();
}

function safeRun(fn) {
  return async function (...args) {
    try {
      return await fn.apply(this, args);
    } catch (e) {
      console.error('[safeRun]', fn.name || 'anonymous', e);
      showToast('Something went wrong: ' + (e && e.message ? e.message : 'unknown error'), 'error');
    }
  };
}

/* ============================================================
 * VALIDATION / DATE HELPERS
 * ============================================================ */

function isMonday(dateStr) {
  if (!dateStr) return false;
  const d = new Date(dateStr + 'T00:00:00');
  if (isNaN(d.getTime())) return false;
  return d.getDay() === 1;
}

function validateTermConfig({ firstMonday, numWeeks }) {
  if (!firstMonday) return 'Please pick a date for the first Monday.';
  if (!isMonday(firstMonday)) return 'The first Monday must actually be a Monday.';
  const nw = parseInt(numWeeks, 10);
  if (isNaN(nw) || nw < 10 || nw > 15) return 'Number of weeks must be between 10 and 15.';
  return null;
}

/**
 * Convert a Date object to a YYYY-MM-DD string using LOCAL calendar fields.
 * This avoids the UTC offset bug that toISOString() causes in UTC+ timezones.
 */
function toLocalIso(date) {
  if (!date || !(date instanceof Date) || isNaN(date.getTime())) return '';
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

/**
 * Today's date in YYYY-MM-DD using LOCAL time.
 */
function todayIso() {
  return toLocalIso(new Date());
}

function getInitials(name) {
  if (!name) return '??';
  const parts = String(name).split(' ').filter(n => n.length > 0);
  if (parts.length === 0) return '??';
  const initials = parts.map(n => n[0]).join('').substring(0, 2).toUpperCase();
  return initials || '??';
}

function normalizeGender(gender) {
  if (!gender) return 'other';
  const g = String(gender).trim().toLowerCase();
  if (g === 'm' || g === 'male' || g === 'boy' || g === 'b') return 'male';
  if (g === 'f' || g === 'female' || g === 'girl' || g === 'g') return 'female';
  return 'other';
}

function genderSortRank(gender) {
  const g = normalizeGender(gender);
  if (g === 'male') return 0;
  if (g === 'female') return 1;
  return 2;
}

function sortStudentsByGenderThenName(items) {
  if (!Array.isArray(items)) return [];
  return [...items].sort((a, b) => {
    const sA = a && a.student ? a.student : a;
    const sB = b && b.student ? b.student : b;
    const gA = genderSortRank(sA ? sA.gender : '');
    const gB = genderSortRank(sB ? sB.gender : '');
    if (gA !== gB) return gA - gB;
    return (sA && sA.name ? sA.name : '').localeCompare(sB && sB.name ? sB.name : '');
  });
}

function formatShortDate(dateStr) {
  if (!dateStr) return '—';
  const d = new Date(dateStr + 'T00:00:00');
  if (isNaN(d.getTime())) return 'Invalid date';
  return d.toLocaleDateString('en-US', { weekday: 'short', year: 'numeric', month: 'short', day: 'numeric' });
}

function formatLongDate(dateStr) {
  if (!dateStr) return '—';
  const d = new Date(dateStr + 'T00:00:00');
  if (isNaN(d.getTime())) return 'Invalid date';
  return d.toLocaleDateString('en-US', { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' });
}

function utf8ToBase64(str) {
  const bytes = new TextEncoder().encode(str);
  const chunkSize = 0x8000;
  let binary = '';
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary);
}

function downloadFile(filename, content, mimeType) {
  mimeType = mimeType || 'application/octet-stream';

  if (window.AndroidBridge && typeof window.AndroidBridge.saveFile === 'function') {
    try {
      const base64 = utf8ToBase64(content);
      const ok = window.AndroidBridge.saveFile(filename, base64, mimeType);
      if (ok) {
        showToast('Saved to Downloads: ' + filename, 'success');
      } else {
        showToast('Could not save file. Check permissions.', 'error');
      }
    } catch (e) {
      console.error('Android save failed:', e);
      showToast('Could not save file (bridge error).', 'error');
    }
    return;
  }

  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  showToast('Download started', 'success');
}

async function shareContent(filename, content, mimeType, asFile) {
  mimeType = mimeType || 'application/octet-stream';
  asFile = asFile !== false;

  if (window.AndroidBridge) {
    try {
      if (asFile && typeof window.AndroidBridge.shareFile === 'function') {
        const base64 = utf8ToBase64(content);
        const ok = window.AndroidBridge.shareFile(filename, base64, mimeType);
        return !!ok;
      } else if (!asFile && typeof window.AndroidBridge.shareText === 'function') {
        const ok = window.AndroidBridge.shareText(content);
        return !!ok;
      }
    } catch (e) {
      console.error('Android share failed:', e);
    }
  }

  if (navigator.share) {
    try {
      if (asFile) {
        const blob = new Blob([content], { type: mimeType });
        const file = new File([blob], filename, { type: mimeType });
        if (navigator.canShare && navigator.canShare({ files: [file] })) {
          await navigator.share({ files: [file], title: filename });
          return true;
        }
      }
      await navigator.share({ title: filename, text: content.substring(0, 5000) });
      return true;
    } catch (e) {
      if (e && e.name === 'AbortError') return false;
      console.error('Web share failed:', e);
      return false;
    }
  }

  showToast('Sharing is not available on this device.', 'warn');
  return false;
}

function openDownloadsFolder() {
  if (window.AndroidBridge && typeof window.AndroidBridge.openDownloads === 'function') {
    try {
      window.AndroidBridge.openDownloads();
    } catch (e) {
      console.error('openDownloads failed:', e);
      showToast('Could not open Downloads folder.', 'error');
    }
  } else {
    showToast('Downloads folder not accessible from here.', 'warn');
  }
}

function printHtml(html) {
  const iframe = document.createElement('iframe');
  iframe.setAttribute('aria-hidden', 'true');
  iframe.style.position = 'fixed';
  iframe.style.right = '0';
  iframe.style.bottom = '0';
  iframe.style.width = '0';
  iframe.style.height = '0';
  iframe.style.border = '0';
  document.body.appendChild(iframe);

  const cleanup = () => {
    setTimeout(() => {
      if (iframe.parentNode) iframe.parentNode.removeChild(iframe);
    }, 500);
  };

  // Use srcdoc so the load event reliably fires after the document is ready.
  const onLoad = () => {
    try {
      iframe.contentWindow.focus();
      iframe.contentWindow.print();
    } catch (e) {
      console.error('Print failed:', e);
      showToast('Printing not supported on this device.', 'warn');
    }
    cleanup();
  };

  if ('srcdoc' in iframe) {
    iframe.onload = onLoad;
    iframe.srcdoc = html;
  } else {
    // Fallback for very old browsers
    const doc = iframe.contentWindow.document;
    doc.open();
    doc.write(html);
    doc.close();
    setTimeout(onLoad, 250);
  }
}

// Expose globally
window.APP_VERSION = APP_VERSION;
window.escapeHtml = escapeHtml;
window.showToast = showToast;
window.appAlert = appAlert;
window.appConfirm = appConfirm;
window.appPrompt = appPrompt;
window.appChoice = appChoice;
window.showSkeleton = showSkeleton;
window.hideSkeleton = hideSkeleton;
window.showLoading = showLoading;
window.hideLoading = hideLoading;
window.safeRun = safeRun;
window.isMonday = isMonday;
window.validateTermConfig = validateTermConfig;
window.toLocalIso = toLocalIso;
window.todayIso = todayIso;
window.getInitials = getInitials;
window.normalizeGender = normalizeGender;
window.genderSortRank = genderSortRank;
window.sortStudentsByGenderThenName = sortStudentsByGenderThenName;
window.formatShortDate = formatShortDate;
window.formatLongDate = formatLongDate;
window.utf8ToBase64 = utf8ToBase64;
window.downloadFile = downloadFile;
window.shareContent = shareContent;
window.openDownloadsFolder = openDownloadsFolder;
window.printHtml = printHtml; 