// Shared browser UI helpers: icons, toasts, modals, confirms. No DOM access at
// import time (only inside the helper functions).

import { escapeHtml } from './format.js';

const ICONS = {
  plane: '<path d="M21.5 3.2 2.6 10.6l6.1 2.3 2.3 6.4 3.1-4.9 5.1 3.2z"/><path d="M8.7 12.9 21.5 3.2"/>',
  notes: '<path d="M6 2.8h8.5L19 7.3v13.9H6z"/><path d="M14.2 2.8v4.7H19"/><path d="M9 12h7M9 15.5h7M9 8.5h2.5"/>',
  pages: '<path d="M4 5.2c2.6-1.2 5.3-1.2 8 0 2.7-1.2 5.4-1.2 8 0v13.6c-2.6-1.2-5.3-1.2-8 0-2.7-1.2-5.4-1.2-8 0z"/><path d="M12 5.2v13.6M7 9h2.5M7 12h2.5M14.5 9H17M14.5 12H17"/>',
  topics: '<path d="M3.5 11.6V4.5a1 1 0 0 1 1-1h7.1l9 9-7.9 7.9z"/><circle cx="8" cy="8" r="1.4"/>',
  sources: '<path d="M4 4.5h6.5l2 2H20v13H4z"/><path d="M4 9h16"/><path d="M9 13h6M9 16h4"/>',
  sync: '<path d="M20 12a8 8 0 0 1-13.7 5.6L4 15.4"/><path d="M4 12a8 8 0 0 1 13.7-5.6L20 8.6"/><path d="M4 20v-4.6h4.6M20 4v4.6h-4.6"/>',
  search: '<circle cx="10.8" cy="10.8" r="6.8"/><path d="m16 16 4.6 4.6"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  trash: '<path d="M4 7h16M9 7V4.5h6V7M6.5 7l.9 13h9.2l.9-13M10 11v5.5M14 11v5.5"/>',
  menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
  close: '<path d="M6 6l12 12M18 6 6 18"/>',
  back: '<path d="M19 12H5M11 6l-6 6 6 6"/>',
  logout: '<path d="M10 4H5v16h5M15 8l4 4-4 4M19 12H9"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4.5 20c1-3.7 4-5.5 7.5-5.5s6.5 1.8 7.5 5.5"/>',
  offline: '<path d="M4 4l16 16"/><path d="M8.5 8.6A8.5 8.5 0 0 1 20 12.3M4 12.3a8.4 8.4 0 0 1 2.6-2.7M7.8 15.6a6 6 0 0 1 8.2-.6"/><circle cx="12" cy="19" r=".6"/>',
  cloud: '<path d="M7 18.5h10.2a4.3 4.3 0 0 0 .7-8.5A6 6 0 0 0 6.2 9 4.8 4.8 0 0 0 7 18.5z"/>',
  check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>',
  warning: '<path d="M12 4 2.8 20h18.4z"/><path d="M12 10v4.5"/><circle cx="12" cy="17.2" r=".4"/>',
  preview: '<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
  edit: '<path d="M4 20h4L19.2 8.8l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
  chevron: '<path d="m9 5 7 7-7 7"/>',
  link: '<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1.2 1.2"/><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1.2-1.2"/>',
  path: '<circle cx="6" cy="18" r="2.2"/><circle cx="18" cy="6" r="2.2"/><path d="M8 18h6a4 4 0 0 0 0-8h-4a4 4 0 0 1 0-8"/>',
  text: '<path d="M5 6h14M12 6v13M9 19h6"/>',
  refresh: '<path d="M20 5v5h-5"/><path d="M19.2 10A8 8 0 1 0 20 14"/>',
  spinner: '<path d="M12 3a9 9 0 1 0 9 9" />',
};

const FILLED = new Set(['plane']);

/** Return inline SVG markup for an icon. */
export function icon(name, size = 18) {
  const body = ICONS[name] || ICONS.notes;
  const fill = FILLED.has(name) ? ' fill="currentColor" stroke="none"' : ' fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"';
  return `<svg class="icon icon-${name}" width="${size}" height="${size}" viewBox="0 0 24 24"${fill} aria-hidden="true" focusable="false">${body}</svg>`;
}

export function $(selector, root = document) {
  return root.querySelector(selector);
}

export function $$(selector, root = document) {
  return [...root.querySelectorAll(selector)];
}

/** Show a transient toast. Returns a dismiss function. */
export function showToast(message, { type = 'info', duration = 3200, action = null } = {}) {
  const root = document.getElementById('toasts');
  if (!root) return () => {};
  const el = document.createElement('div');
  el.className = `toast toast-${type}`;
  el.setAttribute('role', type === 'error' || type === 'warn' ? 'alert' : 'status');
  const iconName = type === 'success' ? 'check' : type === 'warn' ? 'warning' : type === 'error' ? 'warning' : 'cloud';
  el.innerHTML = `<span class="toast-icon">${icon(iconName, 17)}</span><span class="toast-msg">${escapeHtml(message)}</span>`;
  if (action && typeof action.onClick === 'function') {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'toast-action';
    btn.textContent = action.label || '查看';
    btn.addEventListener('click', () => {
      dismiss();
      action.onClick();
    });
    el.appendChild(btn);
  }
  root.appendChild(el);
  let timer = null;
  const dismiss = () => {
    if (timer) clearTimeout(timer);
    el.classList.add('toast-out');
    setTimeout(() => el.remove(), 200);
  };
  if (duration > 0) timer = setTimeout(dismiss, duration);
  return dismiss;
}

let activeModalCleanup = null;

/** Close whichever modal is open (if any). */
export function closeModal() {
  if (activeModalCleanup) {
    const fn = activeModalCleanup;
    activeModalCleanup = null;
    fn();
  }
}

/**
 * Open a modal dialog. onSubmit(result) may be async and may throw Error whose
 * message is shown inline (keeping the dialog open).
 */
export function openModal({
  title,
  subtitle = '',
  body = '',
  submitLabel = '确定',
  cancelLabel = '取消',
  danger = false,
  hideCancel = false,
  onSubmit = () => true,
  onOpen = null,
  onClose = null,
} = {}) {
  closeModal();
  const root = document.getElementById('modal-root');
  const previousFocus = document.activeElement;
  root.innerHTML = `
    <div class="modal-backdrop" data-modal-backdrop>
      <div class="modal-card ${danger ? 'modal-danger' : ''}" role="dialog" aria-modal="true" aria-labelledby="modal-title" tabindex="-1">
        <div class="modal-head">
          <div>
            <h2 id="modal-title">${escapeHtml(title || '')}</h2>
            ${subtitle ? `<p class="modal-sub">${escapeHtml(subtitle)}</p>` : ''}
          </div>
          <button type="button" class="icon-btn modal-x" data-modal-close aria-label="关闭">${icon('close', 18)}</button>
        </div>
        <form class="modal-form" novalidate>
          <div class="modal-body">${body}</div>
          <p class="modal-error" role="alert" hidden></p>
          <div class="modal-actions">
            ${hideCancel ? '' : `<button type="button" class="btn btn-ghost" data-modal-close>${escapeHtml(cancelLabel)}</button>`}
            <button type="submit" class="btn ${danger ? 'btn-danger' : 'btn-primary'}">${escapeHtml(submitLabel)}</button>
          </div>
        </form>
      </div>
    </div>`;
  const card = root.querySelector('.modal-card');
  const form = root.querySelector('.modal-form');
  const errorEl = root.querySelector('.modal-error');
  const submitBtn = form.querySelector('button[type="submit"]');
  let busy = false;
  let closed = false;

  const cleanup = () => {
    if (closed) return;
    closed = true;
    if (activeModalCleanup === cleanup) activeModalCleanup = null;
    document.removeEventListener('keydown', onKey, true);
    root.innerHTML = '';
    if (previousFocus && typeof previousFocus.focus === 'function') {
      try {
        previousFocus.focus({ preventScroll: true });
      } catch {
        /* ignore */
      }
    }
    if (typeof onClose === 'function') {
      try {
        onClose();
      } catch {
        /* ignore */
      }
    }
  };
  activeModalCleanup = cleanup;

  function onKey(e) {
    if (e.key === 'Escape') {
      e.preventDefault();
      cleanup();
    } else if (e.key === 'Tab') {
      const focusables = [...card.querySelectorAll('button, input, select, textarea, [href], [tabindex]:not([tabindex="-1"])')].filter(
        (n) => !n.disabled && n.offsetParent !== null
      );
      if (!focusables.length) return;
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      if (e.shiftKey && document.activeElement === first) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault();
        first.focus();
      }
    }
  }
  document.addEventListener('keydown', onKey, true);
  root.querySelectorAll('[data-modal-close]').forEach((b) => b.addEventListener('click', cleanup));
  root.querySelector('[data-modal-backdrop]').addEventListener('mousedown', (e) => {
    if (e.target === e.currentTarget) cleanup();
  });

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (busy) return;
    errorEl.hidden = true;
    busy = true;
    submitBtn.disabled = true;
    submitBtn.classList.add('is-busy');
    try {
      const result = await onSubmit(form);
      if (result !== false) cleanup();
    } catch (err) {
      errorEl.textContent = (err && err.message) || String(err);
      errorEl.hidden = false;
    } finally {
      busy = false;
      if (!closed) {
        submitBtn.disabled = false;
        submitBtn.classList.remove('is-busy');
      }
    }
  });

  const firstField = card.querySelector('.modal-body input:not([type="hidden"]), .modal-body textarea, .modal-body select');
  (firstField || card).focus();
  if (typeof onOpen === 'function') onOpen(card, form);
  return cleanup;
}

/** Promise-based confirm dialog. Resolves true when confirmed. */
export function confirmDialog({ title, message, confirmLabel = '删除', cancelLabel = '取消', danger = true }) {
  return new Promise((resolve) => {
    let confirmed = false;
    openModal({
      title,
      body: `<p class="confirm-text">${escapeHtml(message)}</p>`,
      submitLabel: confirmLabel,
      cancelLabel,
      danger,
      onSubmit: () => {
        confirmed = true;
        return true;
      },
      onClose: () => resolve(confirmed),
    });
  });
}
