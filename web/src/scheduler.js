// Auto-sync scheduler: ties local edits, network events, visibility/focus and a
// periodic timer to engine.syncNow(). DOM-free by way of injected globals so it
// can be unit tested in Node.

export function createAutoSync({
  engine,
  win = typeof window !== 'undefined' ? window : null,
  doc = typeof document !== 'undefined' ? document : null,
  editDebounceMs = 1500,
  intervalMs = 30_000,
  isOnline = () => true,
  onResult = () => {},
  onError = () => {},
  onStateHint = () => {},
  setTimeoutFn = (fn, ms) => setTimeout(fn, ms),
  clearTimeoutFn = (id) => clearTimeout(id),
  setIntervalFn = (fn, ms) => setInterval(fn, ms),
  clearIntervalFn = (id) => clearInterval(id),
} = {}) {
  if (!engine) throw new Error('createAutoSync requires an engine');
  let started = false;
  let editTimer = null;
  let periodic = null;
  let lastRunReason = null;
  let disposed = false;

  const automaticAllowed = () => {
    const st = engine.getState();
    if (disposed) return false;
    if (st.status === 'signedOut' || st.status === 'authRequired') return false;
    if (st.status === 'syncing') return false; // one run at a time; skip piled timers
    return true;
  };

  async function trigger(reason = 'manual', { force = false } = {}) {
    if (disposed) return null;
    if (!force) {
      if (!isOnline()) {
        onStateHint({ reason, skipped: 'offline' });
        return null;
      }
      if (!automaticAllowed()) {
        const st = engine.getState();
        onStateHint({ reason, skipped: st.status });
        return null;
      }
    }
    lastRunReason = reason;
    try {
      const res = await engine.syncNow();
      try {
        onResult(res, reason);
      } catch {
        /* listener errors must not break the scheduler */
      }
      return res;
    } catch (err) {
      try {
        onError(err, reason);
      } catch {
        /* ignore */
      }
      return {
        ok: false,
        pushed: 0,
        pulled: 0,
        conflicts: 0,
        message: (err && err.message) || '同步失败',
      };
    }
  }

  function notifyEdit() {
    if (disposed) return;
    if (editTimer !== null) clearTimeoutFn(editTimer);
    editTimer = setTimeoutFn(() => {
      editTimer = null;
      trigger('edit');
    }, editDebounceMs);
  }

  function clearEditTimer() {
    if (editTimer !== null) {
      clearTimeoutFn(editTimer);
      editTimer = null;
    }
  }

  /** If a debounced edit-sync is pending, fire it right now (e.g. on pagehide). */
  function flushPendingEdit() {
    if (editTimer === null) return null;
    clearEditTimer();
    return trigger('flush');
  }

  const onOnline = () => {
    onStateHint({ reason: 'online', online: true });
    trigger('online');
  };
  const onOffline = () => onStateHint({ reason: 'offline', online: false });
  const onVisible = () => {
    if (!doc || doc.visibilityState === 'visible') trigger('visible');
  };
  const onFocus = () => trigger('focus');
  const onPageHide = () => {
    flushPendingEdit();
  };

  function start() {
    if (started) return;
    started = true;
    if (win && typeof win.addEventListener === 'function') {
      win.addEventListener('online', onOnline);
      win.addEventListener('offline', onOffline);
      win.addEventListener('focus', onFocus);
      win.addEventListener('pagehide', onPageHide);
    }
    if (doc && typeof doc.addEventListener === 'function') {
      doc.addEventListener('visibilitychange', onVisible);
    }
    if (intervalMs > 0) {
      periodic = setIntervalFn(() => trigger('interval'), intervalMs);
    }
  }

  function stop() {
    if (!started) return;
    started = false;
    if (win && typeof win.removeEventListener === 'function') {
      win.removeEventListener('online', onOnline);
      win.removeEventListener('offline', onOffline);
      win.removeEventListener('focus', onFocus);
      win.removeEventListener('pagehide', onPageHide);
    }
    if (doc && typeof doc.removeEventListener === 'function') {
      doc.removeEventListener('visibilitychange', onVisible);
    }
    if (periodic !== null) {
      clearIntervalFn(periodic);
      periodic = null;
    }
    clearEditTimer();
  }

  function dispose() {
    stop();
    disposed = true;
  }

  return {
    trigger,
    notifyEdit,
    flushPendingEdit,
    start,
    stop,
    dispose,
    get lastRunReason() {
      return lastRunReason;
    },
    get started() {
      return started;
    },
  };
}
