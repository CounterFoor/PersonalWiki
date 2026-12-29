// Small pure formatting helpers shared by the web UI (no DOM APIs at import time).

export function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function pad2(n) {
  return String(n).padStart(2, '0');
}

/** Short clock string: HH:mm for today, MM-DD HH:mm otherwise. */
export function formatClock(ts, now = Date.now()) {
  const n = Number(ts);
  if (!Number.isFinite(n) || n <= 0) return '';
  const d = new Date(n);
  const today = new Date(now);
  const sameDay =
    d.getFullYear() === today.getFullYear() && d.getMonth() === today.getMonth() && d.getDate() === today.getDate();
  const time = `${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
  if (sameDay) return time;
  const sameYear = d.getFullYear() === today.getFullYear();
  const date = `${sameYear ? '' : d.getFullYear() + '-'}${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
  return `${date} ${time}`;
}

/** Relative time label, e.g. 刚刚 / 5 分钟前 / 昨天. */
export function relativeTime(ts, now = Date.now()) {
  const n = Number(ts);
  if (!Number.isFinite(n) || n <= 0) return '';
  const diff = now - n;
  if (diff < 45_000) return '刚刚';
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)} 分钟前`;
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)} 小时前`;
  if (diff < 172_800_000) return '昨天';
  const d = new Date(n);
  const y = new Date(now);
  if (d.getFullYear() === y.getFullYear()) return `${d.getMonth() + 1} 月 ${d.getDate()} 日`;
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

/** Plain-text excerpt for list rows. */
export function excerpt(text, max = 84) {
  const flat = String(text ?? '')
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/[#>*`_~[\]()!-]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  if (flat.length <= max) return flat;
  return flat.slice(0, max).trimEnd() + '…';
}

/**
 * Human-readable sync status for the UI.
 * @param {{status:string,message?:string,lastSyncAt?:number,username?:string}} engineState
 * @param {boolean} online navigator.onLine
 */
export function syncStatusInfo(engineState, online = true) {
  const state = engineState || { status: 'signedOut' };
  if (!online) {
    return {
      tone: 'offline',
      text: state.status === 'signedOut' ? '离线 · 本地模式' : '离线模式',
      hint: '更改已保存在本地，联网后会自动同步',
    };
  }
  switch (state.status) {
    case 'syncing':
      return { tone: 'syncing', text: '同步中…', hint: state.message || '' };
    case 'authRequired':
      return { tone: 'error', text: '登录已失效', hint: state.message || '请重新登录（本地数据已保留）' };
    case 'error':
      return { tone: 'error', text: '同步失败', hint: state.message || '同步失败' };
    case 'synced': {
      const clock = formatClock(state.lastSyncAt);
      return { tone: 'synced', text: clock ? `已同步 ${clock}` : '已同步', hint: state.message || '' };
    }
    case 'idle':
      return {
        tone: state.lastSyncAt ? 'synced' : 'idle',
        text: state.lastSyncAt ? `已同步 ${formatClock(state.lastSyncAt)}` : '等待同步',
        hint: state.message || '',
      };
    default:
      return {
        tone: 'signedOut',
        text: state.username ? '未登录 · 本地模式' : '未登录',
        hint: '登录后即可把本地内容同步到云端',
      };
  }
}

/** Count of pending (dirty) entries in a meta object. */
export function pendingCount(meta) {
  if (!meta || !meta.dirty) return 0;
  let n = 0;
  for (const map of Object.values(meta.dirty)) {
    if (map && typeof map === 'object') n += Object.keys(map).length;
  }
  return n;
}
