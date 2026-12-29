// 羽记 · Plume Web — application shell.
// Wires the DOM to the framework-free sync engine, local store and PWA shell.
// All user content going into innerHTML passes through escapeHtml(), except
// Markdown preview which goes through renderMarkdown() (escape-first).

import {
  escapeHtml,
  formatClock,
  relativeTime,
  excerpt,
  syncStatusInfo,
  pendingCount,
} from './src/format.js';
import { renderMarkdown } from './src/markdown.js';
import { icon, $, $$, showToast, openModal, closeModal, confirmDialog } from './src/ui.js';
import { SyncEngine, generateId } from './src/sync-engine.js';
import { openBrowserStorage } from './src/store.js';
import { namespaceFor, guestNamespaceFor, isGuestNamespace } from './src/storage.js';
import {
  ApiClient,
  normalizeServerUrl,
  canonicalServerUrl,
  validateCredentials,
} from './src/api.js';
import { checkPagePath, parseTags, KEY_FIELD } from './src/records.js';
import { createAutoSync } from './src/scheduler.js';

// ---------------------------------------------------------------------------
// Constants
// ---------------------------------------------------------------------------

const PREFS_KEY = 'plume.web.prefs.v1';
const SAVE_DEBOUNCE_MS = 500;
const EDIT_SYNC_DEBOUNCE_MS = 1500;
const AUTO_SYNC_INTERVAL_MS = 30_000;

const KIND_CFG = {
  notes: {
    title: '笔记',
    itemName: '笔记',
    unit: '条',
    icon: 'notes',
    newLabel: '新建笔记',
    placeholder: '搜索标题、正文、标签…',
    searchLabel: '搜索笔记',
    emptyTitle: '还没有笔记',
    emptyText: '记下第一条想法。内容先保存在本机，登录后自动同步到云端。',
    emptyEditorTitle: '选择或新建一条笔记',
    emptyEditorText: '在左侧列表中选择笔记开始编辑；也可以点击「新建笔记」写下第一条。',
    deleteTitle: '删除这条笔记？',
  },
  pages: {
    title: '知识页',
    itemName: '知识页',
    unit: '篇',
    icon: 'pages',
    newLabel: '新建知识页',
    placeholder: '搜索标题、路径、描述、标签…',
    searchLabel: '搜索知识页',
    emptyTitle: '还没有知识页',
    emptyText: '知识页用路径组织（例如 concepts/my-page.md），可设置主题、标签与 Markdown 正文。',
    emptyEditorTitle: '选择或新建一篇知识页',
    emptyEditorText: '知识页适合整理长期沉淀的内容。在左侧选择一篇开始编辑，或新建一个路径。',
    deleteTitle: '删除这篇知识页？',
  },
  topics: {
    title: '主题',
    itemName: '主题',
    unit: '个',
    icon: 'topics',
    newLabel: '新建主题',
    placeholder: '搜索主题名称或描述…',
    searchLabel: '搜索主题',
    emptyTitle: '还没有主题',
    emptyText: '用主题给知识页分组并着色，例如「机器学习」「读书笔记」。',
    emptyEditorTitle: '选择或新建一个主题',
    emptyEditorText: '主题用来给知识页分类与着色；删除主题不会删除归属于它的知识页。',
    deleteTitle: '删除这个主题？',
  },
  sources: {
    title: '来源',
    itemName: '来源',
    unit: '个',
    icon: 'sources',
    newLabel: '新建来源',
    placeholder: '搜索文件名、类型、标签、内容…',
    searchLabel: '搜索来源',
    emptyTitle: '还没有来源',
    emptyText: '记录资料来源（文件名、类型、页数、内容与批注），方便日后回溯引用。',
    emptyEditorTitle: '选择或新建一个来源',
    emptyEditorText: '来源记录一本书、一篇文章或一份资料的元信息、内容与批注。',
    deleteTitle: '删除这个来源？',
  },
};

const TOPIC_COLORS = ['#434CD6', '#147D74', '#B4611E', '#7C3AED', '#0E7490', '#BE185D', '#4D7C0F', '#8B5E34'];

// ---------------------------------------------------------------------------
// State
// ---------------------------------------------------------------------------

function emptyRecords() {
  return { notes: [], pages: [], topics: [], sources: [] };
}

const state = {
  prefs: { serverUrl: '', lastUsername: '', namespace: '', lastKind: 'notes' },
  namespace: '',
  storage: null,
  storageKind: '',
  engine: null,
  autoSync: null,
  meta: null,
  records: emptyRecords(),
  kind: 'notes',
  selectedKey: null,
  editor: null,
  search: '',
  filterTag: null,
  filterTopic: 'all',
  online: true,
  authTab: 'login',
  authBusy: false,
  loggingOut: false,
  authNotified: false,
  swRegistration: null,
};

let saveTimer = null;
const windowFetch = (input, init) => window.fetch(input, init);

// ---------------------------------------------------------------------------
// Small helpers
// ---------------------------------------------------------------------------

function errText(err) {
  return (err && err.message) || String(err);
}

function keyOf(kind, rec) {
  return rec ? rec[KEY_FIELD[kind]] : undefined;
}

function liveRecords(kind) {
  const list = (state.records[kind] || []).filter((r) => r && r.deleted !== true);
  const field = KEY_FIELD[kind];
  list.sort((a, b) => {
    const d = (b.updatedAt || 0) - (a.updatedAt || 0);
    if (d !== 0) return d;
    const ka = String(a[field] ?? '');
    const kb = String(b[field] ?? '');
    return ka < kb ? -1 : ka > kb ? 1 : 0;
  });
  return list;
}

function sortedTopics() {
  return liveRecords('topics')
    .slice()
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || ''), 'zh'));
}

function topicById(id) {
  if (!id) return null;
  return (state.records.topics || []).find((t) => t.id === id && t.deleted !== true) || null;
}

function hashString(s) {
  let h = 0;
  for (const ch of String(s)) h = (h * 31 + ch.codePointAt(0)) >>> 0;
  return h;
}

function topicColor(id) {
  if (!id) return 'var(--faint)';
  const t = topicById(id);
  const seed = t ? `${t.name || ''}${t.id || ''}` : String(id);
  return TOPIC_COLORS[hashString(seed) % TOPIC_COLORS.length];
}

function isDirty(kind, key) {
  return !!(state.meta && state.meta.dirty && state.meta.dirty[kind] && state.meta.dirty[kind][key]);
}

function countText(text) {
  const s = String(text || '');
  if (!s) return '0 字';
  const chars = s.replace(/\s/g, '').length;
  const lines = s.split('\n').length;
  return `${chars} 字 · ${lines} 行`;
}

function todayIso() {
  const d = new Date();
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

function titleFromPath(path) {
  const seg = String(path).split('/').pop() || path;
  return seg.replace(/\.(md|markdown|txt)$/i, '') || seg;
}

// ---------------------------------------------------------------------------
// Preferences (localStorage; non-critical)
// ---------------------------------------------------------------------------

function loadPrefs() {
  let raw = null;
  try {
    raw = JSON.parse(window.localStorage.getItem(PREFS_KEY) || 'null');
  } catch {
    raw = null;
  }
  const p = raw && typeof raw === 'object' ? raw : {};
  const prefs = {
    serverUrl: typeof p.serverUrl === 'string' ? p.serverUrl : '',
    lastUsername: typeof p.lastUsername === 'string' ? p.lastUsername : '',
    namespace: typeof p.namespace === 'string' ? p.namespace : '',
    lastKind: KIND_CFG[p.lastKind] ? p.lastKind : 'notes',
  };
  // Only namespaces produced by namespaceFor()/guestNamespaceFor() are accepted.
  if (!/^(acct|guest)@[^\u0000-\u001f]{1,300}$/.test(prefs.namespace)) prefs.namespace = '';
  state.prefs = prefs;
  state.kind = prefs.lastKind;
}

function savePrefs(patch) {
  state.prefs = { ...state.prefs, ...patch };
  try {
    window.localStorage.setItem(PREFS_KEY, JSON.stringify(state.prefs));
  } catch {
    /* private mode / quota — preferences are best-effort */
  }
}

// ---------------------------------------------------------------------------
// Auth screen
// ---------------------------------------------------------------------------

function showAuthError(message) {
  const el = $('#auth-error');
  el.textContent = message;
  el.hidden = false;
}

function hideAuthError() {
  const el = $('#auth-error');
  el.textContent = '';
  el.hidden = true;
}

function setAuthBusy(busy) {
  state.authBusy = busy;
  const btn = $('#auth-submit');
  btn.disabled = busy;
  btn.classList.toggle('is-busy', busy);
  btn.setAttribute('aria-busy', busy ? 'true' : 'false');
}

function updateAuthServerSummary() {
  const input = $('#auth-server');
  const summary = $('#auth-server-summary');
  const v = input.value.trim();
  summary.textContent = v || '当前站点';
}

function setAuthTab(tab) {
  state.authTab = tab === 'register' ? 'register' : 'login';
  $$('[data-auth-tab]').forEach((b) => {
    const active = b.dataset.authTab === state.authTab;
    b.classList.toggle('is-active', active);
    b.setAttribute('aria-selected', active ? 'true' : 'false');
    b.tabIndex = active ? 0 : -1;
  });
  const isReg = state.authTab === 'register';
  $('#auth-submit').textContent = isReg ? '注册并登录' : '登录';
  $('#auth-password').setAttribute('autocomplete', isReg ? 'new-password' : 'current-password');
  $('#auth-username').placeholder = isReg ? '3–64 位：字母、数字、_ . -' : '用户名';
  hideAuthError();
}

function togglePassword() {
  const input = $('#auth-password');
  const btn = $('#auth-password-toggle');
  const show = input.type === 'password';
  input.type = show ? 'text' : 'password';
  btn.textContent = show ? '隐藏' : '显示';
  btn.setAttribute('aria-pressed', show ? 'true' : 'false');
  btn.setAttribute('aria-label', show ? '隐藏密码' : '显示密码');
}

function showAuthScreen() {
  closeModal();
  closeDrawer();
  $('#app').hidden = true;
  $('#auth-screen').hidden = false;
  $('#auth-password').value = '';
  $('#auth-password').type = 'password';
  const toggle = $('#auth-password-toggle');
  toggle.textContent = '显示';
  toggle.setAttribute('aria-pressed', 'false');
  toggle.setAttribute('aria-label', '显示密码');
  $('#auth-username').value = state.prefs.lastUsername || '';
  $('#auth-server').value = state.prefs.serverUrl || '';
  $('#auth-server-details').open = !!state.prefs.serverUrl;
  setAuthTab('login');
  updateAuthServerSummary();
  setTimeout(() => {
    const target = state.prefs.lastUsername ? $('#auth-password') : $('#auth-username');
    try {
      target.focus({ preventScroll: true });
    } catch {
      /* ignore */
    }
  }, 40);
}

async function onAuthSubmit(e) {
  e.preventDefault();
  if (state.authBusy) return;
  const mode = state.authTab === 'register' ? 'register' : 'login';
  const username = $('#auth-username').value.trim();
  const password = $('#auth-password').value;
  const serverInput = $('#auth-server').value.trim();
  hideAuthError();

  const problem = validateCredentials(username, password, { forRegister: mode === 'register' });
  if (problem) {
    showAuthError(problem);
    return;
  }
  let normalized;
  let canonical;
  try {
    normalized = normalizeServerUrl(serverInput);
    canonical = canonicalServerUrl(normalized, window.location.origin);
  } catch (err) {
    showAuthError(errText(err));
    return;
  }

  const ns = namespaceFor(canonical, username);
  setAuthBusy(true);
  try {
    if (state.namespace !== ns || !state.engine) {
      await openNamespace(ns, { persist: false });
    }
    const res =
      mode === 'register'
        ? await state.engine.register({ serverUrl: normalized, username, password })
        : await state.engine.login({ serverUrl: normalized, username, password });
    const meta = await state.engine.getMeta();
    if (!meta || !meta.token) {
      showAuthError((res && res.message) || '登录失败，请稍后重试');
      return;
    }
    savePrefs({ serverUrl: canonical, lastUsername: meta.username || username, namespace: ns });
    await afterEnterApp(res, mode === 'register' ? '注册成功' : '登录成功');
  } catch (err) {
    showAuthError(errText(err));
  } finally {
    setAuthBusy(false);
  }
}

async function enterGuestMode() {
  if (state.authBusy) return;
  setAuthBusy(true);
  try {
    const ns = guestNamespaceFor('');
    if (state.namespace !== ns || !state.engine) {
      await openNamespace(ns, { persist: false });
    }
    savePrefs({ namespace: ns });
    await reloadFromStorage();
    state.selectedKey = null;
    state.editor = null;
    state.authNotified = false;
    enterApp();
    renderEditor();
    renderChrome();
    showToast('已进入本地模式：内容只保存在这台设备上', { type: 'info', duration: 3500 });
  } catch (err) {
    showAuthError(`无法进入本地模式：${errText(err)}`);
  } finally {
    setAuthBusy(false);
  }
}

async function relogin() {
  await flushPendingSave();
  const meta = state.meta || {};
  if (meta.username) state.prefs.lastUsername = meta.username;
  if (meta.serverUrl !== undefined && meta.serverUrl !== null) {
    try {
      state.prefs.serverUrl = canonicalServerUrl(meta.serverUrl, window.location.origin);
    } catch {
      /* keep previous */
    }
  }
  showAuthScreen();
  showToast('请重新登录；本地数据已保留', { type: 'info', duration: 3500 });
}

// ---------------------------------------------------------------------------
// Namespace / engine lifecycle
// ---------------------------------------------------------------------------

async function openNamespace(namespace, { persist = false } = {}) {
  if (state.autoSync) {
    state.autoSync.dispose();
    state.autoSync = null;
  }
  const opened = await openBrowserStorage(namespace);
  const engine = new SyncEngine({
    storage: opened.storage,
    fetchImpl: windowFetch,
    apiFactory: (serverUrl) => new ApiClient({ serverUrl, fetchImpl: windowFetch }),
    onChange: () => {
      if (state.engine === engine) {
        renderSyncCard();
        renderBanner();
      }
    },
  });
  await engine.init();
  state.namespace = namespace;
  state.storage = opened.storage;
  state.storageKind = opened.kind;
  state.engine = engine;
  await reloadFromStorage();
  setupAutoSync(engine);
  if (persist) savePrefs({ namespace });
}

function setupAutoSync(engine) {
  state.autoSync = createAutoSync({
    engine,
    win: window,
    doc: document,
    editDebounceMs: EDIT_SYNC_DEBOUNCE_MS,
    intervalMs: AUTO_SYNC_INTERVAL_MS,
    isOnline: () => state.online,
    onResult: (res, reason) => {
      handleSyncResult(res, reason).catch((err) => {
        showToast(`同步结果处理失败：${errText(err)}`, { type: 'error' });
      });
    },
    onError: () => {
      renderSyncCard();
      renderBanner();
    },
    onStateHint: () => {
      renderSyncCard();
    },
  });
  state.autoSync.start();
}

async function reloadFromStorage() {
  const storage = state.storage;
  const [meta, notes, pages, sources, topics] = await Promise.all([
    storage.getMeta(),
    storage.getAll('notes'),
    storage.getAll('pages'),
    storage.getAll('sources'),
    storage.getAll('topics'),
  ]);
  state.meta = meta;
  state.records = { notes, pages, sources, topics };
}

async function refreshMeta() {
  state.meta = await state.engine.getMeta();
}

function enterApp() {
  closeModal();
  closeDrawer();
  $('#auth-screen').hidden = true;
  $('#app').hidden = false;
  document.body.dataset.view = 'list';
}

async function afterEnterApp(res, okPrefix) {
  state.authNotified = false;
  await reloadFromStorage();
  state.selectedKey = null;
  state.editor = null;
  enterApp();
  const summary = {
    ok: !!(res && res.ok),
    pushed: (res && res.pushed) || 0,
    pulled: (res && res.pulled) || 0,
    conflicts: (res && res.conflicts) || 0,
    message: (res && res.message) || '',
    authRequired: !!(res && res.authRequired),
  };
  await handleSyncResult(summary, 'login', okPrefix);
}

// ---------------------------------------------------------------------------
// Sync
// ---------------------------------------------------------------------------

async function onManualSync() {
  if (!state.engine) return;
  const st = state.engine.getState();
  if (st.status === 'authRequired') {
    relogin();
    return;
  }
  if (!state.meta || !state.meta.token) {
    showToast('登录后才能同步到云端，本地内容不受影响', { type: 'info', duration: 3000 });
    showAuthScreen();
    return;
  }
  if (st.status === 'syncing') return;
  await flushPendingSave();
  await state.autoSync.trigger('manual', { force: true });
}

function notifyAuthRequired(message) {
  renderSyncCard();
  renderBanner();
  if (state.authNotified) return;
  state.authNotified = true;
  showToast(message || '登录已失效，请重新登录（本地数据已保留）', {
    type: 'error',
    duration: 6500,
    action: { label: '重新登录', onClick: () => relogin() },
  });
}

async function handleSyncResult(res, reason, okPrefix) {
  if (!res) return;
  try {
    await reloadFromStorage();
  } catch (err) {
    showToast(`读取本地数据失败：${errText(err)}`, { type: 'error', duration: 4500 });
  }
  syncEditorWithStore();
  renderChrome();

  if (res.ok) {
    state.authNotified = false;
    if (res.conflicts > 0) {
      showToast(`${res.conflicts} 条冲突已采用云端版本`, { type: 'warn', duration: 6500 });
    }
    if (reason === 'manual') {
      const parts = [];
      if (res.pushed > 0) parts.push(`上传 ${res.pushed} 条`);
      if (res.pulled > 0) parts.push(`下载 ${res.pulled} 条`);
      showToast(parts.length ? `同步完成：${parts.join('，')}` : '已是最新，无需同步', {
        type: 'success',
        duration: 2600,
      });
    } else if (reason === 'login') {
      const parts = [];
      if (res.pushed > 0) parts.push(`上传 ${res.pushed} 条`);
      if (res.pulled > 0) parts.push(`下载 ${res.pulled} 条`);
      const suffix = parts.length ? `，${parts.join('，')}` : '';
      showToast(`${okPrefix || '登录成功'}${suffix}`, { type: 'success', duration: 3000 });
    }
  } else if (res.authRequired || state.engine.getState().status === 'authRequired') {
    notifyAuthRequired(res.message);
  } else if (reason === 'manual' || reason === 'login') {
    const prefix = reason === 'login' ? `${okPrefix || '登录成功'}，但同步失败：` : '';
    showToast(`${prefix}${res.message || '同步失败'}`, { type: 'error', duration: 5000 });
  }
}

// ---------------------------------------------------------------------------
// Chrome rendering (nav, list, sync card, account, banner)
// ---------------------------------------------------------------------------

function renderChrome() {
  renderNav();
  renderList();
  renderSyncCard();
  renderAccount();
  renderBanner();
}

function renderNav() {
  $$('[data-count]').forEach((el) => {
    const kind = el.dataset.count;
    el.textContent = String((state.records[kind] || []).length);
  });
  $$('[data-nav]').forEach((el) => {
    const active = el.dataset.nav === state.kind;
    el.classList.toggle('is-active', active);
    if (active) el.setAttribute('aria-current', 'page');
    else el.removeAttribute('aria-current');
  });
  const mt = $('#mobile-title');
  if (mt) mt.textContent = `羽记 · ${KIND_CFG[state.kind].title}`;
}

function renderSyncCard() {
  const card = $('#sync-card');
  if (!card || !state.engine) return;
  const st = state.engine.getState();
  const info = syncStatusInfo(st, state.online);
  const hasToken = !!(state.meta && state.meta.token);
  const pending = pendingCount(state.meta);
  let text = info.text;
  let hint = info.hint || '';
  if (st.status === 'signedOut' && !hasToken) {
    // Distinguish "guest / local mode" from "not logged in yet".
    text = isGuestNamespace(state.namespace) ? '本地模式 · 未登录' : '未登录';
    hint = '登录后即可把本地内容同步到云端';
  }
  card.dataset.tone = info.tone;
  $('#sync-text').textContent = text;
  $('#sync-hint').textContent = hint;
  const metaEl = $('#sync-meta');
  let metaText = '';
  if (st.status === 'authRequired') metaText = '本地数据已保留';
  else if (pending > 0) metaText = `待同步 ${pending} 条`;
  if (metaText) {
    metaEl.textContent = metaText;
    metaEl.hidden = false;
  } else {
    metaEl.hidden = true;
  }
  const busy = st.status === 'syncing';
  const btn = $('#sync-now-btn');
  btn.disabled = busy;
  btn.classList.toggle('is-busy', busy);
  const label = busy ? '同步中…' : st.status === 'authRequired' ? '重新登录' : hasToken ? '立即同步' : '登录并同步';
  $('#sync-now-label').textContent = label;
  const mbtn = $('#mobile-sync-btn');
  if (mbtn) {
    mbtn.classList.toggle('is-syncing', busy);
    mbtn.setAttribute('aria-label', busy ? '同步中' : st.status === 'authRequired' ? '重新登录' : '立即同步');
  }
}

function renderAccount() {
  const meta = state.meta;
  const st = state.engine ? state.engine.getState() : {};
  const username = meta && meta.username ? meta.username : null;
  const guest = isGuestNamespace(state.namespace);
  $('#account-name').textContent = username || (guest ? '本地模式' : '未登录');
  let serverLabel = '仅保存在本机';
  if (meta && meta.serverUrl) {
    try {
      serverLabel = new URL(meta.serverUrl).host;
    } catch {
      serverLabel = meta.serverUrl;
    }
  } else if (username || (meta && meta.token)) {
    serverLabel = '当前站点';
  }
  if (st.status === 'authRequired') serverLabel = '登录已失效';
  $('#account-server').textContent = serverLabel;
  $('#account-avatar').textContent = username ? Array.from(username)[0].toUpperCase() : '本';
  const logout = $('#logout-btn');
  const title = meta && meta.token ? '退出登录' : '去登录';
  logout.title = title;
  logout.setAttribute('aria-label', title);
}

function renderBanner() {
  const slot = $('#banner-slot');
  if (!slot) return;
  const st = state.engine ? state.engine.getState() : {};
  const hasToken = !!(state.meta && state.meta.token);
  let html = '';
  if (hasToken && (st.status === 'authRequired' || (state.meta && state.meta.needsLogin))) {
    html = `<div class="banner banner-error" role="alert"><span class="banner-ic">${icon('warning', 16)}</span><span class="banner-text">登录已失效，本地数据已保留。重新登录后会继续同步。</span><button type="button" class="btn btn-primary" data-banner-act="relogin">重新登录</button></div>`;
  } else if (!state.online) {
    html = `<div class="banner banner-warn" role="status"><span class="banner-ic">${icon('offline', 16)}</span><span class="banner-text">当前离线，更改会保存在本机，联网后自动同步。</span></div>`;
  }
  slot.innerHTML = html;
}

// ---------------------------------------------------------------------------
// List rendering
// ---------------------------------------------------------------------------

function searchText(kind, r) {
  switch (kind) {
    case 'notes':
      return `${r.title || ''}\n${r.content || ''}\n${(r.tags || []).join(' ')}`;
    case 'pages': {
      const t = topicById(r.topicId);
      return `${r.title || ''}\n${r.path || ''}\n${r.description || ''}\n${(r.tags || []).join(' ')}\n${r.body || ''}\n${t ? t.name || '' : ''}`;
    }
    case 'topics':
      return `${r.name || ''}\n${r.description || ''}`;
    case 'sources':
      return `${r.filename || ''}\n${r.fileType || ''}\n${r.annotationsText || ''}\n${r.content || ''}\n${(r.tags || []).join(' ')}`;
    default:
      return '';
  }
}

function filterRecords(kind, all) {
  let items = all;
  const q = state.search.trim().toLowerCase();
  if (q) items = items.filter((r) => searchText(kind, r).toLowerCase().includes(q));
  if (kind === 'pages' && state.filterTopic !== 'all') items = items.filter((r) => r.topicId === state.filterTopic);
  if (kind === 'notes' && state.filterTag) items = items.filter((r) => (r.tags || []).includes(state.filterTag));
  return items;
}

function applyFilter(value) {
  const kind = state.kind;
  if (value === 'all') {
    if (kind === 'pages') state.filterTopic = 'all';
    if (kind === 'notes') state.filterTag = null;
  } else if (kind === 'pages') {
    state.filterTopic = value;
  } else if (kind === 'notes') {
    state.filterTag = value.startsWith('tag:') ? value.slice(4) : value;
  }
  renderList();
}

function clearFilters() {
  state.search = '';
  state.filterTag = null;
  state.filterTopic = 'all';
  const si = $('#search-input');
  if (si) si.value = '';
  const sc = $('#search-clear');
  if (sc) sc.hidden = true;
  renderList();
}

function renderFilterRow(kind, all) {
  const row = $('#filter-row');
  let chips = [];
  if (kind === 'pages') {
    const topics = sortedTopics();
    if (topics.length) {
      const counts = new Map();
      for (const p of all) if (p.topicId) counts.set(p.topicId, (counts.get(p.topicId) || 0) + 1);
      chips.push({ value: 'all', label: `全部 ${all.length}`, active: state.filterTopic === 'all' });
      for (const t of topics) {
        chips.push({
          value: t.id,
          label: `${t.name || '未命名主题'} ${counts.get(t.id) || 0}`,
          dot: topicColor(t.id),
          active: state.filterTopic === t.id,
        });
      }
    }
  } else if (kind === 'notes') {
    const counts = new Map();
    for (const n of all) for (const tg of n.tags || []) counts.set(tg, (counts.get(tg) || 0) + 1);
    if (counts.size) {
      const tags = [...counts.entries()]
        .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'zh'))
        .slice(0, 10);
      chips.push({ value: 'all', label: `全部 ${all.length}`, active: !state.filterTag });
      for (const [tag, n] of tags) {
        chips.push({ value: `tag:${tag}`, label: `#${tag} ${n}`, active: state.filterTag === tag });
      }
    }
  }
  if (!chips.length) {
    row.hidden = true;
    row.innerHTML = '';
    return;
  }
  row.hidden = false;
  row.innerHTML = chips
    .map(
      (c) =>
        `<button type="button" class="chip${c.active ? ' is-active' : ''}" data-filter="${escapeHtml(c.value)}" aria-pressed="${c.active ? 'true' : 'false'}">${
          c.dot ? `<span class="topic-dot" style="background:${c.dot}"></span>` : ''
        }<span>${escapeHtml(c.label)}</span></button>`
    )
    .join('');
}

function dirtyDotHtml() {
  return `<span class="li-dirty" role="img" aria-label="有未同步的更改" title="有未同步的更改"></span>`;
}

function metaPartsHtml(parts) {
  return parts
    .filter((p) => p !== null && p !== undefined && p !== '')
    .map((p) => (typeof p === 'string' ? `<span>${escapeHtml(p)}</span>` : p))
    .join('<span class="meta-sep">·</span>');
}

function tagsMetaHtml(tags, max = 3) {
  const list = tags || [];
  if (!list.length) return '';
  const shown = list.slice(0, max).map((t) => `<span class="li-tag">#${escapeHtml(t)}</span>`).join('');
  const more = list.length > max ? `<span>+${list.length - max}</span>` : '';
  return shown + more;
}

function listItemInner(kind, r) {
  const dirty = isDirty(kind, r);
  if (kind === 'notes') {
    const title = r.title || '';
    const ex = excerpt(r.content || '', 90);
    return {
      head: `<span class="li-title${title ? '' : ' is-untitled'}">${escapeHtml(title || '无标题笔记')}</span>${dirty ? dirtyDotHtml() : ''}`,
      body: `${ex ? `<div class="li-excerpt">${escapeHtml(ex)}</div>` : ''}`,
      meta: metaPartsHtml([relativeTime(r.updatedAt), tagsMetaHtml(r.tags, 3)]),
    };
  }
  if (kind === 'pages') {
    const title = r.title || '';
    const ex = excerpt(r.description || r.body || '', 90);
    const t = topicById(r.topicId);
    const topicPart = r.topicId
      ? `<span class="li-topic"><span class="topic-dot" style="background:${topicColor(r.topicId)}"></span>${escapeHtml(t ? t.name || '未命名主题' : '未命名主题')}</span>`
      : '';
    return {
      head: `<span class="li-title${title ? '' : ' is-untitled'}">${escapeHtml(title || titleFromPath(r.path) || '未命名页面')}</span>${dirty ? dirtyDotHtml() : ''}`,
      body: `${ex ? `<div class="li-excerpt">${escapeHtml(ex)}</div>` : ''}<div class="li-path">${escapeHtml(r.path)}</div>`,
      meta: metaPartsHtml([topicPart, relativeTime(r.updatedAt), tagsMetaHtml(r.tags, 2)]),
    };
  }
  if (kind === 'topics') {
    const pagesCount = (state.records.pages || []).filter((p) => p.deleted !== true && p.topicId === r.id).length;
    const ex = excerpt(r.description || '', 90);
    return {
      head: `<span class="topic-dot" style="background:${topicColor(r.id)}"></span><span class="li-title${r.name ? '' : ' is-untitled'}">${escapeHtml(r.name || '未命名主题')}</span>${dirty ? dirtyDotHtml() : ''}`,
      body: `${ex ? `<div class="li-excerpt">${escapeHtml(ex)}</div>` : ''}`,
      meta: metaPartsHtml([`${pagesCount} 篇知识页`, relativeTime(r.updatedAt)]),
    };
  }
  // sources
  const title = r.filename || '';
  const ex = excerpt(r.annotationsText || r.content || '', 90);
  const typePart = r.fileType ? `<span class="li-tag">${escapeHtml(r.fileType)}</span>` : '';
  return {
    head: `<span class="li-title${title ? '' : ' is-untitled'}">${escapeHtml(title || '未命名来源')}</span>${dirty ? dirtyDotHtml() : ''}`,
    body: `${ex ? `<div class="li-excerpt">${escapeHtml(ex)}</div>` : ''}`,
    meta: metaPartsHtml([typePart, `${r.pageCount || 0} 页`, relativeTime(r.updatedAt), tagsMetaHtml(r.tags, 2)]),
  };
}

function listItemHtml(kind, r) {
  const key = keyOf(kind, r);
  const active = state.selectedKey === key && state.editor && state.editor.kind === kind;
  const inner = listItemInner(kind, r);
  return `<div role="listitem"><button type="button" class="list-item${active ? ' is-active' : ''}" data-key="${escapeHtml(key)}"${
    active ? ' aria-current="true"' : ''
  }><span class="li-head">${inner.head}</span>${inner.body}<span class="li-meta">${inner.meta}</span></button></div>`;
}

function emptyListHtml(kind) {
  const cfg = KIND_CFG[kind];
  return `<div class="list-empty"><span class="empty-art">${icon(cfg.icon, 26)}</span><h3>${escapeHtml(cfg.emptyTitle)}</h3><p>${escapeHtml(cfg.emptyText)}</p><button type="button" class="btn btn-primary" data-empty-new><span class="btn-ic">${icon('plus', 15)}</span><span>${escapeHtml(cfg.newLabel)}</span></button></div>`;
}

function renderList() {
  const kind = state.kind;
  const cfg = KIND_CFG[kind];
  const searchInput = $('#search-input');
  if (searchInput) {
    if (searchInput.value !== state.search) searchInput.value = state.search;
    searchInput.placeholder = cfg.placeholder;
    searchInput.setAttribute('aria-label', cfg.searchLabel);
  }
  const sc = $('#search-clear');
  if (sc) sc.hidden = !state.search;
  $('#list-title').textContent = cfg.title;
  $('#new-label').textContent = cfg.newLabel;

  const all = liveRecords(kind);
  // Validate filters against the current data.
  if (kind === 'pages' && state.filterTopic !== 'all' && !(state.records.topics || []).some((t) => t.id === state.filterTopic && t.deleted !== true)) {
    state.filterTopic = 'all';
  }
  if (kind === 'notes' && state.filterTag && !all.some((n) => (n.tags || []).includes(state.filterTag))) {
    state.filterTag = null;
  }
  renderFilterRow(kind, all);

  const items = filterRecords(kind, all);
  const filtered = !!state.search.trim() || (kind === 'pages' && state.filterTopic !== 'all') || (kind === 'notes' && !!state.filterTag);
  $('#list-subtitle').textContent = filtered
    ? `显示 ${items.length} / 共 ${all.length} ${cfg.unit}`
    : `共 ${all.length} ${cfg.unit}`;

  const scroll = $('#list-scroll');
  if (items.length === 0) {
    scroll.innerHTML =
      all.length === 0
        ? emptyListHtml(kind)
        : `<div class="list-empty"><span class="empty-art">${icon('search', 24)}</span><h3>没有找到匹配的${escapeHtml(cfg.itemName)}</h3><p>换个关键词试试，或者清除当前的搜索与筛选条件。</p><button type="button" class="btn btn-ghost" data-clear-filter>清除搜索与筛选</button></div>`;
  } else {
    scroll.innerHTML = items.map((r) => listItemHtml(kind, r)).join('');
  }
}

// ---------------------------------------------------------------------------
// Editor rendering
// ---------------------------------------------------------------------------

function emptyEditorHtml() {
  const cfg = KIND_CFG[state.kind];
  return `<div class="editor-empty">
    <span class="empty-art">${icon(cfg.icon, 30)}</span>
    <h3>${escapeHtml(cfg.emptyEditorTitle)}</h3>
    <p>${escapeHtml(cfg.emptyEditorText)}</p>
    <div class="hints"><span>${icon('edit', 15)} 编辑自动保存在本机</span><span>${icon('cloud', 15)} 登录后自动同步</span></div>
  </div>`;
}

function editorTopHtml(kindLabel, iconName) {
  return `<div class="editor-top">
    <button type="button" class="back-btn" data-act="back">${icon('back', 16)}<span>返回</span></button>
    <span class="kind-badge">${icon(iconName, 13)}<span>${escapeHtml(kindLabel)}</span></span>
    <span class="editor-spacer"></span>
    <span class="save-state" id="editor-save-state" data-state="saved" role="status" aria-live="polite"><span class="save-dot"></span><span id="save-state-text">已保存</span></span>
    <button type="button" class="icon-btn ghost-danger" data-act="delete" id="editor-delete-btn">${icon('trash', 15)}<span>删除</span></button>
  </div>`;
}

function toolbarHtml() {
  return `<div class="editor-toolbar">
    <div class="seg" role="group" aria-label="编辑或预览">
      <button type="button" data-mode="edit" class="is-active" aria-pressed="true">${icon('edit', 14)}<span>编辑</span></button>
      <button type="button" data-mode="preview" aria-pressed="false">${icon('preview', 14)}<span>预览</span></button>
    </div>
    <span class="word-count" id="word-count"></span>
  </div>`;
}

function bottomMetaHtml(dirty) {
  return `<div class="bottom-meta">
    <span class="meta-info">${icon('cloud', 14)}<span id="meta-updated"></span></span>
    <span class="dirty-flag" id="dirty-flag"${dirty ? '' : ' hidden'}>有未同步的更改</span>
  </div>`;
}

function tagPreviewHtml(tags) {
  return (tags || []).map((t) => `<span class="li-tag">#${escapeHtml(t)}</span>`).join('');
}

function topicOptionsHtml(selected) {
  const topics = sortedTopics();
  return (
    `<option value="">无主题</option>` +
    topics
      .map(
        (t) =>
          `<option value="${escapeHtml(t.id)}"${t.id === selected ? ' selected' : ''}>${escapeHtml(t.name || '未命名主题')}</option>`
      )
      .join('')
  );
}

function renderEditor() {
  const pane = $('#editor-pane');
  if (!pane) return;
  const ed = state.editor;
  if (!ed) {
    pane.innerHTML = emptyEditorHtml();
    return;
  }
  const kind = ed.kind;
  const d = ed.draft;
  const dirty = isDirty(kind, ed.key);
  let html = '';

  if (kind === 'notes') {
    html = `<div class="editor-inner" data-kind="notes">
      ${editorTopHtml('笔记', 'notes')}
      <input class="title-input" id="f-title" type="text" placeholder="无标题笔记" aria-label="笔记标题" value="${escapeHtml(d.title || '')}" autocomplete="off" spellcheck="false">
      <div class="fields-row">
        <div class="tags-field field">
          <label for="f-tags">标签</label>
          <input id="f-tags" type="text" placeholder="用逗号或 # 分隔，例如：读书, #灵感" value="${escapeHtml((d.tags || []).join(', '))}" autocomplete="off" spellcheck="false">
          <div class="tag-preview" id="tag-preview">${tagPreviewHtml(d.tags)}</div>
        </div>
      </div>
      ${toolbarHtml()}
      <textarea class="body-input" id="f-content" placeholder="开始书写… 支持 Markdown 语法" aria-label="笔记正文" spellcheck="false">${escapeHtml(d.content || '')}</textarea>
      <div class="markdown-body preview-pane" id="f-preview" hidden></div>
      ${bottomMetaHtml(dirty)}
    </div>`;
  } else if (kind === 'pages') {
    html = `<div class="editor-inner" data-kind="pages">
      ${editorTopHtml('知识页', 'pages')}
      <input class="title-input" id="f-title" type="text" placeholder="页面标题" aria-label="页面标题" value="${escapeHtml(d.title || '')}" autocomplete="off" spellcheck="false">
      <div class="path-row"><span class="path-pill">${icon('path', 13)}<span>${escapeHtml(d.path || '')}</span></span></div>
      <div class="fields-row">
        <div class="field">
          <label for="f-topic">所属主题</label>
          <select id="f-topic">${topicOptionsHtml(d.topicId)}</select>
        </div>
        <div class="field">
          <label for="f-desc">简介</label>
          <input id="f-desc" type="text" placeholder="一句话说明这一页" value="${escapeHtml(d.description || '')}" autocomplete="off">
        </div>
        <div class="tags-field field">
          <label for="f-tags">标签</label>
          <input id="f-tags" type="text" placeholder="用逗号或 # 分隔" value="${escapeHtml((d.tags || []).join(', '))}" autocomplete="off" spellcheck="false">
          <div class="tag-preview" id="tag-preview">${tagPreviewHtml(d.tags)}</div>
        </div>
      </div>
      ${toolbarHtml()}
      <textarea class="body-input" id="f-body" placeholder="正文（Markdown）…" aria-label="页面正文" spellcheck="false">${escapeHtml(d.body || '')}</textarea>
      <div class="markdown-body preview-pane" id="f-preview" hidden></div>
      ${bottomMetaHtml(dirty)}
    </div>`;
  } else if (kind === 'topics') {
    const pages = liveRecords('pages').filter((p) => p.topicId === d.id);
    const listHtml = pages.length
      ? pages
          .map(
            (p) =>
              `<button type="button" class="topic-page-row" data-open-page="${escapeHtml(p.path)}"><span class="tpr-title">${escapeHtml(p.title || titleFromPath(p.path) || '未命名页面')}</span><span class="tpr-path">${escapeHtml(p.path)}</span></button>`
          )
          .join('')
      : `<p class="muted-note">还没有知识页使用这个主题。打开任意知识页，在「所属主题」里选择它即可归类。</p>`;
    html = `<div class="editor-inner" data-kind="topics">
      ${editorTopHtml('主题', 'topics')}
      <input class="title-input" id="f-name" type="text" placeholder="主题名称" aria-label="主题名称" value="${escapeHtml(d.name || '')}" autocomplete="off">
      <div class="field">
        <label for="f-desc">说明</label>
        <textarea id="f-desc" class="body-input short" placeholder="这个主题涵盖什么？" aria-label="主题说明">${escapeHtml(d.description || '')}</textarea>
      </div>
      <div class="topic-hero">
        <span class="topic-swatch" style="background:${topicColor(d.id)}"></span>
        <div class="topic-hero-stats">
          <strong>${pages.length} 篇知识页归属于这个主题</strong>
          <span>创建于 ${escapeHtml(formatClock(d.createdAt || 0))} · 上次修改 ${escapeHtml(formatClock(d.updatedAt || 0))}</span>
        </div>
      </div>
      <p class="section-mini-title">${icon('pages', 14)}<span>该主题下的知识页</span></p>
      <div class="topic-page-list">${listHtml}</div>
      ${bottomMetaHtml(dirty)}
    </div>`;
  } else {
    // sources
    html = `<div class="editor-inner" data-kind="sources">
      ${editorTopHtml('来源', 'sources')}
      <input class="title-input" id="f-filename" type="text" placeholder="文件名，例如 attention.pdf" aria-label="文件名" value="${escapeHtml(d.filename || '')}" autocomplete="off" spellcheck="false">
      <div class="fields-row">
        <div class="field">
          <label for="f-filetype">类型</label>
          <input id="f-filetype" type="text" list="filetype-list" placeholder="pdf / epub / md…" value="${escapeHtml(d.fileType || '')}" autocomplete="off" spellcheck="false">
          <datalist id="filetype-list"><option value="pdf"></option><option value="epub"></option><option value="markdown"></option><option value="web"></option><option value="txt"></option><option value="other"></option></datalist>
        </div>
        <div class="field">
          <label for="f-pagecount">页数</label>
          <input id="f-pagecount" type="number" min="0" step="1" inputmode="numeric" value="${escapeHtml(String(d.pageCount ?? 0))}">
        </div>
        <div class="tags-field field">
          <label for="f-tags">标签</label>
          <input id="f-tags" type="text" placeholder="用逗号或 # 分隔" value="${escapeHtml((d.tags || []).join(', '))}" autocomplete="off" spellcheck="false">
          <div class="tag-preview" id="tag-preview">${tagPreviewHtml(d.tags)}</div>
        </div>
      </div>
      <div class="field">
        <label for="f-annot">批注 / 摘录</label>
        <textarea id="f-annot" class="body-input short" placeholder="阅读时的批注与摘录…" aria-label="批注与摘录">${escapeHtml(d.annotationsText || '')}</textarea>
      </div>
      <div class="field">
        <label for="f-content">内容 / 文本</label>
        <textarea id="f-content" class="body-input" placeholder="来源的文本内容，便于全文检索…" aria-label="来源内容">${escapeHtml(d.content || '')}</textarea>
      </div>
      ${bottomMetaHtml(dirty)}
    </div>`;
  }

  pane.innerHTML = html;
  pane.scrollTop = 0;
  // Initial chrome inside the editor.
  updateCount();
  refreshEditorChrome();
  const sf = $('#editor-save-state');
  if (sf) {
    sf.dataset.state = 'saved';
    const stEl = $('#save-state-text');
    if (stEl) stEl.textContent = `已保存 ${formatClock(ed.recordUpdatedAt || 0)}`;
  }
}

function openEditorFor(kind, key) {
  const rec = (state.records[kind] || []).find((r) => keyOf(kind, r) === key);
  if (!rec) {
    state.editor = null;
    state.selectedKey = null;
    return null;
  }
  const draft = { ...rec, tags: Array.isArray(rec.tags) ? [...rec.tags] : [] };
  if (kind === 'pages' && draft.topicId && !(state.records.topics || []).some((t) => t.id === draft.topicId && t.deleted !== true)) {
    draft.topicId = null;
  }
  state.editor = {
    kind,
    key,
    draft,
    recordUpdatedAt: rec.updatedAt,
    dirty: false,
    saving: false,
    mode: 'edit',
  };
  state.selectedKey = key;
  return state.editor;
}

function setSaveState(stateName, text) {
  const el = $('#editor-save-state');
  if (!el) return;
  el.dataset.state = stateName;
  const t = $('#save-state-text');
  if (t) t.textContent = text;
}

function updateCount() {
  const wc = $('#word-count');
  const ed = state.editor;
  if (!wc || !ed) return;
  const d = ed.draft;
  wc.textContent = countText(ed.kind === 'pages' ? d.body : ed.kind === 'notes' ? d.content : ed.kind === 'sources' ? d.annotationsText || d.content : d.description);
}

function refreshEditorChrome() {
  const ed = state.editor;
  if (!ed) return;
  const flag = $('#dirty-flag');
  if (flag) flag.hidden = !isDirty(ed.kind, ed.key);
  const meta = $('#meta-updated');
  if (meta) {
    const ts = ed.draft.updatedAt || ed.recordUpdatedAt || 0;
    meta.textContent = ts ? `上次修改：${formatClock(ts)}` : '尚未保存';
  }
}

function renderTagPreview(tags) {
  const el = $('#tag-preview');
  if (el) el.innerHTML = tagPreviewHtml(tags);
}

function setEditorMode(mode) {
  const ed = state.editor;
  if (!ed) return;
  if (mode !== 'preview') mode = 'edit';
  ed.mode = mode;
  const pane = $('#editor-pane');
  const ta = pane.querySelector('#f-content, #f-body');
  const pv = pane.querySelector('#f-preview');
  if (!ta || !pv) return;
  $$('[data-mode]', pane).forEach((b) => {
    const active = b.dataset.mode === mode;
    b.classList.toggle('is-active', active);
    b.setAttribute('aria-pressed', active ? 'true' : 'false');
  });
  if (mode === 'preview') {
    ta.hidden = true;
    pv.hidden = false;
    const text = ed.kind === 'pages' ? ed.draft.body || '' : ed.draft.content || '';
    pv.innerHTML = text.trim() ? renderMarkdown(text) : '<p class="preview-empty">还没有内容可预览。</p>';
  } else {
    pv.hidden = true;
    ta.hidden = false;
  }
}

/** Re-render the open editor only when its record really changed under it. */
function syncEditorWithStore() {
  const ed = state.editor;
  if (!ed) return;
  if (ed.dirty || ed.saving || saveTimer !== null) return;
  if (ed.kind !== state.kind) return;
  const rec = (state.records[ed.kind] || []).find((r) => keyOf(ed.kind, r) === ed.key);
  if (!rec) {
    state.editor = null;
    state.selectedKey = null;
    renderEditor();
    showToast('当前条目已不存在（可能已在其他设备删除）', { type: 'info', duration: 3500 });
    return;
  }
  if (ed.kind === 'topics') {
    openEditorFor('topics', ed.key);
    renderEditor();
    return;
  }
  if (rec.updatedAt !== ed.recordUpdatedAt) {
    openEditorFor(ed.kind, ed.key);
    renderEditor();
  }
}

// ---------------------------------------------------------------------------
// Editor input & autosave
// ---------------------------------------------------------------------------

function onEditorInput(e) {
  const ed = state.editor;
  if (!ed) return;
  const t = e.target;
  if (!t || !t.id) return;
  const d = ed.draft;
  const isChange = e.type === 'change';
  let changed = true;
  switch (t.id) {
    case 'f-title':
      d.title = t.value;
      break;
    case 'f-name':
      d.name = t.value;
      {
        const sw = $('#editor-pane .topic-swatch');
        if (sw) sw.style.background = topicColor(d.id);
      }
      break;
    case 'f-tags':
      d.tags = parseTags(t.value);
      renderTagPreview(d.tags);
      break;
    case 'f-content':
      d.content = t.value;
      updateCount();
      break;
    case 'f-body':
      d.body = t.value;
      updateCount();
      break;
    case 'f-desc':
      d.description = t.value;
      break;
    case 'f-filename':
      d.filename = t.value;
      break;
    case 'f-filetype':
      d.fileType = t.value;
      break;
    case 'f-pagecount': {
      const n = Math.floor(Number(t.value));
      d.pageCount = Number.isFinite(n) && n > 0 ? n : 0;
      break;
    }
    case 'f-annot':
      d.annotationsText = t.value;
      updateCount();
      break;
    case 'f-topic':
      if (!isChange) changed = false;
      else d.topicId = t.value || null;
      break;
    default:
      changed = false;
  }
  if (!changed) return;

  ed.dirty = true;
  setSaveState('saving', '保存中…');
  if (isChange) {
    if (saveTimer !== null) {
      clearTimeout(saveTimer);
      saveTimer = null;
    }
    flushPendingSave();
    return;
  }
  if (saveTimer !== null) clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    saveTimer = null;
    flushPendingSave();
  }, SAVE_DEBOUNCE_MS);
}

async function flushPendingSave() {
  if (saveTimer !== null) {
    clearTimeout(saveTimer);
    saveTimer = null;
  }
  const ed = state.editor;
  if (!ed || !ed.dirty || ed.saving) return;
  if (!state.engine) return;
  ed.dirty = false;
  ed.saving = true;
  try {
    const kind = ed.kind;
    const wire = await state.engine.saveLocal(kind, ed.draft);
    replaceCached(kind, wire);
    if (state.editor === ed) {
      ed.recordUpdatedAt = wire.updatedAt;
      ed.draft.updatedAt = wire.updatedAt;
      if (kind === 'topics') ed.draft.createdAt = wire.createdAt;
      if (!ed.dirty) setSaveState('saved', `已保存 ${formatClock(wire.updatedAt)}`);
    }
    await refreshMeta();
    renderList();
    renderSyncCard();
    if (state.editor === ed) refreshEditorChrome();
    if (state.autoSync) state.autoSync.notifyEdit();
  } catch (err) {
    ed.dirty = true;
    if (state.editor === ed) setSaveState('error', '保存失败');
    showToast(`保存失败：${errText(err)}`, { type: 'error', duration: 5000 });
  } finally {
    ed.saving = false;
  }
}

function replaceCached(kind, wire) {
  const key = keyOf(kind, wire);
  const list = state.records[kind] || [];
  const idx = list.findIndex((r) => keyOf(kind, r) === key);
  if (idx >= 0) list[idx] = wire;
  else list.push(wire);
  state.records[kind] = list;
}

// ---------------------------------------------------------------------------
// Selection / navigation actions
// ---------------------------------------------------------------------------

function setView(view) {
  document.body.dataset.view = view === 'editor' ? 'editor' : 'list';
}

async function onBack() {
  await flushPendingSave();
  setView('list');
}

async function selectKey(key) {
  if (state.editor && state.editor.key === key && state.editor.kind === state.kind) {
    setView('editor');
    return;
  }
  await flushPendingSave();
  const ed = openEditorFor(state.kind, key);
  renderList();
  renderEditor();
  if (ed) setView('editor');
}

async function setKind(kind) {
  if (!KIND_CFG[kind]) return;
  if (state.kind === kind) {
    setView('list');
    return;
  }
  await flushPendingSave();
  state.kind = kind;
  state.selectedKey = null;
  state.editor = null;
  state.search = '';
  state.filterTag = null;
  state.filterTopic = 'all';
  const si = $('#search-input');
  if (si) si.value = '';
  savePrefs({ lastKind: kind });
  renderEditor();
  renderChrome();
  setView('list');
  const pane = $('#editor-pane');
  if (pane) pane.scrollTop = 0;
}

async function openPageFromTopic(path) {
  if (!(state.records.pages || []).some((p) => p.path === path && p.deleted !== true)) {
    showToast('该页面已不存在', { type: 'warn' });
    return;
  }
  await flushPendingSave();
  state.kind = 'pages';
  state.filterTopic = 'all';
  state.search = '';
  state.filterTag = null;
  savePrefs({ lastKind: 'pages' });
  const ed = openEditorFor('pages', path);
  renderEditor();
  renderChrome();
  if (ed) setView('editor');
}

// ---------------------------------------------------------------------------
// Create / delete
// ---------------------------------------------------------------------------

async function createNew() {
  if (!state.engine) return;
  await flushPendingSave();
  const kind = state.kind;
  if (kind === 'notes') {
    try {
      const wire = await state.engine.saveLocal('notes', { id: generateId(), title: '', content: '', tags: [] });
      replaceCached('notes', wire);
      await refreshMeta();
      openEditorFor('notes', wire.id);
      renderEditor();
      renderChrome();
      setView('editor');
      if (state.autoSync) state.autoSync.notifyEdit();
      focusTitle();
    } catch (err) {
      showToast(`新建笔记失败：${errText(err)}`, { type: 'error' });
    }
  } else if (kind === 'pages') {
    openNewPageModal();
  } else if (kind === 'topics') {
    openNewTopicModal();
  } else {
    openNewSourceModal();
  }
}

function focusTitle() {
  setTimeout(() => {
    const input = $('#editor-pane .title-input');
    if (!input) return;
    try {
      input.focus({ preventScroll: true });
    } catch {
      /* ignore */
    }
  }, 0);
}

function openNewPageModal() {
  const topics = sortedTopics();
  const defaultTopic = state.filterTopic !== 'all' && topics.some((t) => t.id === state.filterTopic) ? state.filterTopic : '';
  const body = `
    <div class="field">
      <label for="np-path">页面路径</label>
      <input id="np-path" name="path" type="text" placeholder="例如 concepts/my-page.md" autocomplete="off" spellcheck="false" autocapitalize="none" required>
      <p class="field-hint">相对路径，以 / 分隔；不能以 / 开头，也不能包含 ..。创建后路径不可修改。</p>
    </div>
    <div class="field">
      <label for="np-title">标题（可选）</label>
      <input id="np-title" name="title" type="text" placeholder="留空则使用文件名" autocomplete="off">
    </div>
    <div class="field">
      <label for="np-topic">所属主题（可选）</label>
      <select id="np-topic" name="topicId"><option value="">无主题</option>${topics
        .map(
          (t) =>
            `<option value="${escapeHtml(t.id)}"${t.id === defaultTopic ? ' selected' : ''}>${escapeHtml(t.name || '未命名主题')}</option>`
        )
        .join('')}</select>
    </div>`;
  openModal({
    title: '新建知识页',
    subtitle: '用路径给页面定位，例如 concepts/my-page.md',
    body,
    submitLabel: '创建页面',
    cancelLabel: '取消',
    onSubmit: async (form) => {
      const path = form.querySelector('#np-path').value.trim();
      const problem = checkPagePath(path);
      if (problem) throw new Error(problem);
      if ((state.records.pages || []).some((p) => p.path === path && p.deleted !== true)) {
        throw new Error('已存在相同路径的知识页，请换一个路径');
      }
      const title = form.querySelector('#np-title').value.trim() || titleFromPath(path);
      const topicId = form.querySelector('#np-topic').value || null;
      const rec = {
        path,
        title,
        description: '',
        date: todayIso(),
        tags: [],
        body: '',
        hasFrontmatter: false,
        topicId,
      };
      try {
        const wire = await state.engine.saveLocal('pages', rec);
        replaceCached('pages', wire);
        await refreshMeta();
        openEditorFor('pages', wire.path);
        renderEditor();
        renderChrome();
        setView('editor');
        if (state.autoSync) state.autoSync.notifyEdit();
        focusTitle();
      } catch (err) {
        throw new Error(`创建失败：${errText(err)}`);
      }
      return true;
    },
  });
}

function openNewTopicModal() {
  const body = `
    <div class="field">
      <label for="nt-name">主题名称</label>
      <input id="nt-name" name="name" type="text" placeholder="例如 机器学习 / 读书笔记" autocomplete="off" required>
    </div>
    <div class="field">
      <label for="nt-desc">说明（可选）</label>
      <textarea id="nt-desc" name="description" rows="3" placeholder="这个主题涵盖什么？"></textarea>
    </div>`;
  openModal({
    title: '新建主题',
    subtitle: '主题用来给知识页分组、着色与筛选',
    body,
    submitLabel: '创建主题',
    cancelLabel: '取消',
    onSubmit: async (form) => {
      const name = form.querySelector('#nt-name').value.trim();
      if (!name) throw new Error('请填写主题名称');
      if (name.length > 200) throw new Error('主题名称不能超过 200 个字符');
      if ((state.records.topics || []).some((t) => t.deleted !== true && String(t.name || '').trim() === name)) {
        throw new Error('已存在同名主题，请换一个名称');
      }
      const description = form.querySelector('#nt-desc').value;
      const now = Date.now();
      const rec = { id: generateId(), name, description, createdAt: now, lastUsedAt: now };
      try {
        const wire = await state.engine.saveLocal('topics', rec);
        replaceCached('topics', wire);
        await refreshMeta();
        openEditorFor('topics', wire.id);
        renderEditor();
        renderChrome();
        setView('editor');
        if (state.autoSync) state.autoSync.notifyEdit();
        focusTitle();
      } catch (err) {
        throw new Error(`创建失败：${errText(err)}`);
      }
      return true;
    },
  });
}

function openNewSourceModal() {
  const body = `
    <div class="field">
      <label for="ns-filename">文件名</label>
      <input id="ns-filename" name="filename" type="text" placeholder="例如 attention-is-all-you-need.pdf" autocomplete="off" spellcheck="false" required>
    </div>
    <div class="fields-row">
      <div class="field">
        <label for="ns-filetype">类型</label>
        <input id="ns-filetype" name="fileType" type="text" list="ns-filetype-list" value="pdf" autocomplete="off" spellcheck="false">
        <datalist id="ns-filetype-list"><option value="pdf"></option><option value="epub"></option><option value="markdown"></option><option value="web"></option><option value="txt"></option><option value="other"></option></datalist>
      </div>
      <div class="field">
        <label for="ns-pagecount">页数</label>
        <input id="ns-pagecount" name="pageCount" type="number" min="0" step="1" inputmode="numeric" value="0">
      </div>
    </div>
    <div class="field">
      <label for="ns-tags">标签（可选）</label>
      <input id="ns-tags" name="tags" type="text" placeholder="用逗号或 # 分隔，例如：论文, 必读" autocomplete="off">
    </div>`;
  openModal({
    title: '新建来源',
    subtitle: '记录资料来源，创建后可继续编辑内容与批注',
    body,
    submitLabel: '创建来源',
    cancelLabel: '取消',
    onSubmit: async (form) => {
      const filename = form.querySelector('#ns-filename').value.trim();
      if (!filename) throw new Error('请填写文件名');
      const fileType = form.querySelector('#ns-filetype').value.trim() || 'other';
      const pcRaw = form.querySelector('#ns-pagecount').value;
      const pc = Math.floor(Number(pcRaw));
      if (pcRaw !== '' && (!Number.isFinite(pc) || pc < 0)) throw new Error('页数必须是不小于 0 的整数');
      const tags = parseTags(form.querySelector('#ns-tags').value);
      const rec = {
        id: generateId(),
        filename,
        fileType,
        pageCount: pcRaw === '' ? 0 : pc,
        content: '',
        annotationsText: '',
        tags,
      };
      try {
        const wire = await state.engine.saveLocal('sources', rec);
        replaceCached('sources', wire);
        await refreshMeta();
        openEditorFor('sources', wire.id);
        renderEditor();
        renderChrome();
        setView('editor');
        if (state.autoSync) state.autoSync.notifyEdit();
        focusTitle();
      } catch (err) {
        throw new Error(`创建失败：${errText(err)}`);
      }
      return true;
    },
  });
}

async function deleteSelected() {
  const ed = state.editor;
  if (!ed) return;
  const { kind, key, draft } = ed;
  const cfg = KIND_CFG[kind];
  let message;
  if (kind === 'notes') {
    message = `笔记「${draft.title || '无标题笔记'}」将被删除，并在下次同步时从云端一并移除。此操作不可撤销。`;
  } else if (kind === 'pages') {
    message = `知识页「${draft.path}」将被删除，并在下次同步时从云端一并移除。此操作不可撤销。`;
  } else if (kind === 'topics') {
    const n = (state.records.pages || []).filter((p) => p.deleted !== true && p.topicId === key).length;
    message = `主题「${draft.name || '未命名主题'}」将被删除${n > 0 ? `；${n} 篇归属于它的知识页会保留，但会变为未归类` : ''}。此操作不可撤销。`;
  } else {
    message = `来源「${draft.filename || '未命名来源'}」将被删除，并在下次同步时从云端一并移除。此操作不可撤销。`;
  }
  const ok = await confirmDialog({ title: cfg.deleteTitle, message, confirmLabel: '删除', cancelLabel: '取消', danger: true });
  if (!ok || state.editor !== ed) return;
  try {
    // Finish any pending write first so it cannot race the delete.
    await flushPendingSave();
    if (kind === 'topics') {
      const pages = (state.records.pages || []).filter((p) => p.deleted !== true && p.topicId === key);
      for (const p of pages) {
        try {
          const wire = await state.engine.saveLocal('pages', { ...p, topicId: null });
          replaceCached('pages', wire);
        } catch {
          /* a page we cannot update is fine — it becomes unassigned on read */
        }
      }
    }
    await state.engine.deleteLocal(kind, key);
    state.editor = null;
    if (state.selectedKey === key) state.selectedKey = null;
    await reloadFromStorage();
    renderEditor();
    renderChrome();
    setView('list');
    if (state.autoSync) state.autoSync.notifyEdit();
    showToast('已删除', { type: 'success', duration: 2000 });
  } catch (err) {
    showToast(`删除失败：${errText(err)}`, { type: 'error', duration: 4500 });
  }
}

// ---------------------------------------------------------------------------
// Logout
// ---------------------------------------------------------------------------

async function onLogout() {
  if (state.loggingOut) return;
  const meta = state.meta;
  if (!meta || !meta.token) {
    await flushPendingSave();
    showAuthScreen();
    return;
  }
  state.loggingOut = true;
  try {
    await flushPendingSave();
    const fresh = await state.engine.getMeta();
    const pending = pendingCount(fresh);
    const ok = await confirmDialog({
      title: '退出登录？',
      message:
        pending > 0
          ? `还有 ${pending} 条更改尚未同步到云端。退出后本地数据仍保存在这台设备上，下次登录会继续同步。`
          : '本地数据仍保存在这台设备上，下次登录同一个账号即可继续使用与同步。',
      confirmLabel: '退出登录',
      cancelLabel: '取消',
      danger: false,
    });
    if (!ok) return;
    if (state.online && pending > 0) {
      showToast('正在上传未同步的更改…', { type: 'info', duration: 1500 });
      try {
        await state.engine.syncNow();
      } catch {
        /* offline / server down — local data is still kept */
      }
    }
    await state.engine.logout();
    savePrefs({ namespace: '' });
    state.meta = null;
    state.editor = null;
    state.selectedKey = null;
    state.records = emptyRecords();
    state.search = '';
    state.filterTag = null;
    state.filterTopic = 'all';
    state.authNotified = false;
    showAuthScreen();
  } catch (err) {
    showToast(`退出失败：${errText(err)}`, { type: 'error' });
  } finally {
    state.loggingOut = false;
  }
}

// ---------------------------------------------------------------------------
// Mobile drawer
// ---------------------------------------------------------------------------

function isMobileLayout() {
  return window.matchMedia('(max-width: 899px)').matches;
}

function openDrawer() {
  document.body.classList.add('drawer-open');
  const bd = $('#drawer-backdrop');
  if (bd) bd.hidden = false;
  const mb = $('#menu-btn');
  if (mb) mb.setAttribute('aria-expanded', 'true');
}

function closeDrawer() {
  document.body.classList.remove('drawer-open');
  const bd = $('#drawer-backdrop');
  if (bd) bd.hidden = true;
  const mb = $('#menu-btn');
  if (mb) mb.setAttribute('aria-expanded', 'false');
}

// ---------------------------------------------------------------------------
// Events
// ---------------------------------------------------------------------------

function bindEvents() {
  // Auth
  $$('[data-auth-tab]').forEach((btn) => btn.addEventListener('click', () => setAuthTab(btn.dataset.authTab)));
  $('#auth-form').addEventListener('submit', onAuthSubmit);
  $('#auth-password-toggle').addEventListener('click', togglePassword);
  $('#auth-server').addEventListener('input', updateAuthServerSummary);
  $('#use-offline-btn').addEventListener('click', enterGuestMode);

  // Navigation
  $$('[data-nav]').forEach((btn) =>
    btn.addEventListener('click', () => {
      closeDrawer();
      setKind(btn.dataset.nav);
    })
  );

  // List pane
  $('#new-btn').addEventListener('click', createNew);
  $('#search-input').addEventListener('input', (e) => {
    state.search = e.target.value;
    $('#search-clear').hidden = !state.search;
    renderList();
  });
  $('#search-clear').addEventListener('click', () => {
    state.search = '';
    $('#search-input').value = '';
    $('#search-clear').hidden = true;
    renderList();
    $('#search-input').focus();
  });
  $('#list-scroll').addEventListener('click', (e) => {
    const clearBtn = e.target.closest('[data-clear-filter]');
    if (clearBtn) {
      clearFilters();
      return;
    }
    const newBtn = e.target.closest('[data-empty-new]');
    if (newBtn) {
      createNew();
      return;
    }
    const item = e.target.closest('.list-item');
    if (item && item.dataset.key !== undefined) selectKey(item.dataset.key);
  });
  $('#filter-row').addEventListener('click', (e) => {
    const chip = e.target.closest('[data-filter]');
    if (chip) applyFilter(chip.dataset.filter);
  });
  $('#banner-slot').addEventListener('click', (e) => {
    if (e.target.closest('[data-banner-act="relogin"]')) relogin();
  });

  // Editor pane (delegated)
  const pane = $('#editor-pane');
  pane.addEventListener('click', (e) => {
    const actBtn = e.target.closest('[data-act]');
    if (actBtn) {
      if (actBtn.dataset.act === 'back') onBack();
      else if (actBtn.dataset.act === 'delete') deleteSelected();
      return;
    }
    const modeBtn = e.target.closest('[data-mode]');
    if (modeBtn) {
      setEditorMode(modeBtn.dataset.mode);
      return;
    }
    const pageRow = e.target.closest('[data-open-page]');
    if (pageRow) openPageFromTopic(pageRow.dataset.openPage);
  });
  pane.addEventListener('input', onEditorInput);
  pane.addEventListener('change', onEditorInput);

  // Sync & account
  $('#sync-now-btn').addEventListener('click', () => {
    if (state.engine && state.engine.getState().status === 'authRequired') relogin();
    else if (state.meta && state.meta.token) onManualSync();
    else {
      showToast('登录后才能同步到云端，本地内容不受影响', { type: 'info', duration: 2800 });
      showAuthScreen();
    }
  });
  $('#mobile-sync-btn').addEventListener('click', () => {
    if (state.engine && state.engine.getState().status === 'authRequired') relogin();
    else if (state.meta && state.meta.token) onManualSync();
    else showAuthScreen();
  });
  $('#logout-btn').addEventListener('click', onLogout);

  // Mobile drawer
  $('#menu-btn').addEventListener('click', openDrawer);
  $('#drawer-close-btn').addEventListener('click', closeDrawer);
  $('#drawer-backdrop').addEventListener('click', closeDrawer);

  // Network
  window.addEventListener('online', () => {
    state.online = true;
    renderSyncCard();
    renderBanner();
  });
  window.addEventListener('offline', () => {
    state.online = false;
    renderSyncCard();
    renderBanner();
  });

  // Save pending edits when the page is hidden or unloaded.
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') flushPendingSave();
  });
  window.addEventListener('pagehide', () => {
    flushPendingSave();
  });

  // Escape closes the mobile drawer (modals handle their own Escape).
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && document.body.classList.contains('drawer-open') && !$('#modal-root').firstElementChild) {
      closeDrawer();
    }
  });
}

function fillStaticIcons() {
  $$('[data-ic]').forEach((el) => {
    const name = el.dataset.ic;
    el.innerHTML = icon(name, name === 'sync' ? 17 : 18);
  });
  const menuBtn = $('#menu-btn');
  if (menuBtn && !menuBtn.querySelector('svg')) menuBtn.innerHTML = icon('menu', 19);
  const xBtn = $('#drawer-close-btn');
  if (xBtn && !xBtn.querySelector('svg')) xBtn.innerHTML = icon('close', 18);
  const logout = $('#logout-btn');
  if (logout && !logout.querySelector('svg')) logout.innerHTML = icon('logout', 17);
}

// ---------------------------------------------------------------------------
// PWA service worker (defensive: no-op on plain http / unsupported browsers)
// ---------------------------------------------------------------------------

function registerServiceWorker() {
  try {
    if (!('serviceWorker' in navigator)) return;
    const { protocol, hostname } = window.location;
    const secure = protocol === 'https:' || hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '[::1]';
    if (!secure) return; // service workers need a secure context; plain http LAN keeps working without it
    navigator.serviceWorker
      .register('./sw.js', { scope: './' })
      .then((reg) => {
        state.swRegistration = reg;
      })
      .catch(() => {
        /* the app works without the service worker */
      });
  } catch {
    /* ignore */
  }
}

// ---------------------------------------------------------------------------
// Boot
// ---------------------------------------------------------------------------

async function boot() {
  fillStaticIcons();
  loadPrefs();
  state.online = navigator.onLine !== false;
  bindEvents();
  registerServiceWorker();

  if (isMobileLayout()) setView('list');

  if (state.prefs.namespace) {
    try {
      await openNamespace(state.prefs.namespace, { persist: false });
      const meta = state.meta;
      const st = state.engine.getState();
      if ((meta && meta.token) || isGuestNamespace(state.namespace)) {
        state.authNotified = false;
        enterApp();
        renderEditor();
        renderChrome();
        if (meta && meta.token && st.status !== 'authRequired') {
          // Background refresh on boot (pull + push nothing).
          state.autoSync.trigger('boot');
        }
      } else {
        showAuthScreen();
      }
    } catch (err) {
      showAuthScreen();
      showAuthError(`打开本地数据失败：${errText(err)}`);
    }
  } else {
    showAuthScreen();
  }
}

boot();
