// Plume Cloud Sync engine — implements the client algorithm of
// docs/cloud-sync-protocol.md §8 exactly. Framework-free and DOM-free so the
// same module runs in browsers and in Node's test runner.
//
// One engine instance is bound to one namespace-scoped storage
// (one account per server URL). Switching account/server means opening
// another storage (see storage.js namespaceFor) and creating a new engine.

import {
  KINDS,
  KEY_FIELD,
  RecordError,
  recordKey,
  normalizeRecord,
  serializeRecord,
  buildTombstone,
} from './records.js';
import {
  ApiClient,
  ApiError,
  validateCredentials,
  normalizeServerUrl,
  authErrorMessage,
  syncErrorMessage,
} from './api.js';
import { defaultMeta } from './storage.js';

export function generateId() {
  const c = globalThis.crypto;
  if (c && typeof c.randomUUID === 'function') return c.randomUUID();
  if (c && typeof c.getRandomValues === 'function') {
    const bytes = new Uint8Array(16);
    c.getRandomValues(bytes);
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }
  return `id-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`;
}

const SEP = '\u0000';
const cloneEntry = (entry) => ({ deleted: !!entry.deleted, updatedAt: entry.updatedAt });

/** Effective wire timestamp: topic updatedAt is derived from lastUsedAt/createdAt. */
function effectiveUpdatedAt(kind, rec) {
  if (!rec) return 0;
  if (kind === 'topics') return Math.max(rec.updatedAt || 0, rec.lastUsedAt || 0, rec.createdAt || 0);
  return rec.updatedAt || 0;
}

export class SyncEngine {
  constructor({
    storage,
    fetchImpl,
    apiFactory,
    now = () => Date.now(),
    uuid = generateId,
    pullLimit = 500,
    pushLimit = 1000,
    maxPushBatches = 100,
    maxPullPages = 500,
    onChange,
  } = {}) {
    if (!storage) throw new Error('SyncEngine requires a storage');
    this.storage = storage;
    this.fetchImpl = fetchImpl;
    this.apiFactory = apiFactory || ((serverUrl) => new ApiClient({ serverUrl, fetchImpl }));
    this.now = now;
    this.uuid = uuid;
    this.pullLimit = pullLimit;
    this.pushLimit = pushLimit;
    this.maxPushBatches = maxPushBatches;
    this.maxPullPages = maxPullPages;
    this.onChange = typeof onChange === 'function' ? onChange : () => {};
    // Promise chain used as a mutex: only one syncNow runs at a time.
    this._chain = Promise.resolve();
    this.state = {
      status: 'signedOut', // signedOut | idle | syncing | synced | error | authRequired
      message: '未登录',
      lastSyncAt: 0,
      username: null,
      serverUrl: '',
      authRequired: false,
    };
  }

  // ---------------------------------------------------------------- state

  getState() {
    return { ...this.state };
  }

  _setState(patch) {
    this.state = { ...this.state, ...patch };
    try {
      this.onChange(this.getState());
    } catch {
      /* a UI listener must never break sync */
    }
  }

  _apiFor(meta) {
    return this.apiFactory(meta.serverUrl || '');
  }

  /** Load persisted meta into the in-memory state (call once after creating). */
  async init() {
    const meta = await this.storage.getMeta();
    if (!meta.token) {
      this._setState({
        status: 'signedOut',
        message: '未登录',
        lastSyncAt: 0,
        username: meta.username || null,
        serverUrl: meta.serverUrl || '',
        authRequired: false,
      });
    } else if (meta.needsLogin) {
      this._setState({
        status: 'authRequired',
        message: '登录已失效，请重新登录（本地数据已保留）',
        lastSyncAt: meta.lastSyncAt || 0,
        username: meta.username || null,
        serverUrl: meta.serverUrl || '',
        authRequired: true,
      });
    } else {
      this._setState({
        status: 'idle',
        message: meta.lastSyncAt ? '已同步' : '等待同步',
        lastSyncAt: meta.lastSyncAt || 0,
        username: meta.username || null,
        serverUrl: meta.serverUrl || '',
        authRequired: false,
      });
    }
    return this.getState();
  }

  async getMeta() {
    return this.storage.getMeta();
  }

  // ---------------------------------------------------------------- local edits (optimistic, local first)

  /** Save a record locally and mark it dirty. Bumps updatedAt monotonically. */
  async saveLocal(kind, record, { updatedAt } = {}) {
    if (!KINDS.includes(kind)) throw new RecordError(`unknown record kind: ${kind}`, kind);
    const key = recordKey(kind, record);
    if (typeof key !== 'string' || key.length === 0) throw new RecordError(`${kind} key is required`, kind);
    const meta = await this.storage.getMeta();
    const prev = await this.storage.get(kind, key);
    const dirtyPrev = meta.dirty[kind] ? meta.dirty[kind][key] : undefined;
    let ts = Math.floor(updatedAt === undefined ? this.now() : updatedAt);
    const floor = Math.max(prev ? prev.updatedAt || 0 : 0, dirtyPrev ? dirtyPrev.updatedAt || 0 : 0);
    if (ts <= floor) ts = floor + 1;
    if (kind === 'topics') {
      ts = Math.max(ts, Math.floor(record.lastUsedAt || 0), Math.floor(record.createdAt || 0));
    }
    const normalized = normalizeRecord(kind, { ...record, updatedAt: ts, deleted: false });
    const wire = serializeRecord(kind, normalized); // validates (§7 limits)
    await this.storage.put(kind, wire);
    meta.dirty[kind] = meta.dirty[kind] || {};
    const existing = meta.dirty[kind][key];
    if (existing && existing.updatedAt > wire.updatedAt) {
      // never move a dirty timestamp backwards
      meta.dirty[kind][key] = { deleted: false, updatedAt: existing.updatedAt };
    } else {
      meta.dirty[kind][key] = { deleted: false, updatedAt: wire.updatedAt };
    }
    await this.storage.setMeta(meta);
    return wire;
  }

  /** Delete a record locally, leaving a dirty tombstone {deleted, updatedAt}. */
  async deleteLocal(kind, key, { updatedAt } = {}) {
    if (!KINDS.includes(kind)) throw new RecordError(`unknown record kind: ${kind}`, kind);
    const meta = await this.storage.getMeta();
    const prev = await this.storage.get(kind, key);
    const dirtyPrev = meta.dirty[kind] ? meta.dirty[kind][key] : undefined;
    let ts = Math.floor(updatedAt === undefined ? this.now() : updatedAt);
    const floor = Math.max(prev ? prev.updatedAt || 0 : 0, dirtyPrev ? dirtyPrev.updatedAt || 0 : 0);
    if (ts <= floor) ts = floor + 1;
    await this.storage.remove(kind, key);
    meta.dirty[kind] = meta.dirty[kind] || {};
    meta.dirty[kind][key] = { deleted: true, updatedAt: ts };
    await this.storage.setMeta(meta);
    return { deleted: true, updatedAt: ts };
  }

  /** Mark a record dirty manually (protocol §9 signature). */
  async markDirty(kind, key, deleted = false, updatedAt) {
    if (!KINDS.includes(kind)) throw new RecordError(`unknown record kind: ${kind}`, kind);
    const meta = await this.storage.getMeta();
    let ts = Math.floor(updatedAt === undefined ? this.now() : updatedAt);
    if (!deleted) {
      const rec = await this.storage.get(kind, key);
      if (rec) {
        ts = Math.max(ts, rec.updatedAt || 0);
        if (kind === 'topics') ts = Math.max(ts, rec.lastUsedAt || 0, rec.createdAt || 0);
      }
    }
    meta.dirty[kind] = meta.dirty[kind] || {};
    const existing = meta.dirty[kind][key];
    if (existing && existing.updatedAt > ts) ts = existing.updatedAt;
    // A newer live dirty entry must not be silently replaced by an older delete.
    const entry = { deleted: !!deleted, updatedAt: ts };
    meta.dirty[kind][key] = entry;
    await this.storage.setMeta(meta);
    return { ...entry };
  }

  /**
   * Mark every local record dirty with its own updatedAt (so local data is
   * backed up on first sync; existing dirty entries — e.g. tombstones — stay).
   */
  async markAllDirty() {
    const meta = await this.storage.getMeta();
    let changed = false;
    for (const kind of KINDS) {
      const records = await this.storage.getAll(kind);
      for (const rec of records) {
        const key = recordKey(kind, rec);
        if (typeof key !== 'string' || key.length === 0) continue;
        meta.dirty[kind] = meta.dirty[kind] || {};
        if (meta.dirty[kind][key]) continue;
        let ts = Number.isFinite(rec.updatedAt) ? rec.updatedAt : 0;
        if (kind === 'topics') ts = Math.max(ts, rec.lastUsedAt || 0, rec.createdAt || 0);
        meta.dirty[kind][key] = { deleted: false, updatedAt: ts };
        changed = true;
      }
    }
    if (changed) await this.storage.setMeta(meta);
    return meta.dirty;
  }

  // ---------------------------------------------------------------- auth

  /** Adopt an already-issued session, mark all local records dirty, then sync. */
  async adoptSession({ serverUrl = '', username, token, userId = null } = {}) {
    if (!token || !username) throw new Error('adoptSession requires token and username');
    const meta = await this.storage.getMeta();
    meta.token = token;
    meta.username = username;
    meta.userId = userId;
    meta.serverUrl = String(serverUrl || '');
    // Fresh login: replay everything from the start so a reset server or a
    // different device history can never leave the client missing records.
    meta.cursor = 0;
    meta.needsLogin = false;
    await this.storage.setMeta(meta);
    await this.markAllDirty();
    return this.syncNow();
  }

  async login({ serverUrl = '', username, password }) {
    return this._authenticate('login', { serverUrl, username, password });
  }

  async register({ serverUrl = '', username, password }) {
    return this._authenticate('register', { serverUrl, username, password });
  }

  async _authenticate(mode, { serverUrl, username, password }) {
    const problem = validateCredentials(username, password, { forRegister: mode === 'register' });
    if (problem) {
      return {
        ok: false,
        pushed: 0,
        pulled: 0,
        conflicts: 0,
        message: problem,
        error: { status: 400, code: 'invalid_request' },
      };
    }
    let normalized;
    try {
      normalized = normalizeServerUrl(serverUrl);
    } catch (err) {
      return {
        ok: false,
        pushed: 0,
        pulled: 0,
        conflicts: 0,
        message: err.message,
        error: { status: 400, code: 'invalid_request' },
      };
    }
    let res;
    try {
      const api = this.apiFactory(normalized);
      res = mode === 'register' ? await api.register(username, password) : await api.login(username, password);
    } catch (err) {
      return {
        ok: false,
        pushed: 0,
        pulled: 0,
        conflicts: 0,
        message: authErrorMessage(err),
        error: { status: err && err.status ? err.status : 0, code: err && err.code ? err.code : 'auth_error' },
      };
    }
    if (!res || typeof res.token !== 'string') {
      return {
        ok: false,
        pushed: 0,
        pulled: 0,
        conflicts: 0,
        message: '服务器返回的登录结果无效',
        error: { status: 0, code: 'invalid_response' },
      };
    }
    const account = (res.user && res.user.username) || username;
    return this.adoptSession({ serverUrl: normalized, username: account, token: res.token, userId: res.user ? res.user.id : null });
  }

  /** Best-effort server logout; clears token/cursor/dirty, keeps local records. */
  async logout() {
    const meta = await this.storage.getMeta();
    if (meta.token) {
      try {
        await this._apiFor(meta).logout(meta.token);
      } catch {
        /* best effort — token revocation is the server's business */
      }
    }
    const fresh = defaultMeta();
    // Remember nothing about the session inside this namespace.
    await this.storage.setMeta(fresh);
    this._setState({
      status: 'signedOut',
      message: '未登录',
      lastSyncAt: 0,
      username: null,
      serverUrl: '',
      authRequired: false,
    });
    return { ok: true, pushed: 0, pulled: 0, conflicts: 0, message: '已退出登录' };
  }

  // ---------------------------------------------------------------- sync

  /** Serialized: concurrent calls are queued and run one after another. */
  syncNow() {
    const run = () => this._syncOnce();
    const p = this._chain.then(run, run);
    // Keep the chain alive even if a run somehow rejects.
    this._chain = p.then(
      () => undefined,
      () => undefined
    );
    return p;
  }

  async _syncOnce() {
    let pushed = 0;
    let pulled = 0;
    let conflicts = 0;
    const meta0 = await this.storage.getMeta();
    if (!meta0.token) {
      this._setState({
        status: 'signedOut',
        message: '未登录',
        lastSyncAt: 0,
        authRequired: false,
        username: meta0.username || null,
        serverUrl: meta0.serverUrl || '',
      });
      return { ok: false, pushed: 0, pulled: 0, conflicts: 0, message: '未登录' };
    }

    this._setState({
      status: 'syncing',
      message: '同步中…',
      authRequired: false,
      username: meta0.username || null,
      serverUrl: meta0.serverUrl || '',
    });

    try {
      // --- a–c. push dirty records in batches of at most pushLimit
      let batches = 0;
      for (;;) {
        if (batches >= this.maxPushBatches) throw new Error('待同步更改过多，已暂停本次同步');
        const meta = await this.storage.getMeta();
        const { changes, sent, count } = await this._buildPushBatch(meta);
        if (count === 0) break;
        batches++;
        const res = await this._apiFor(meta).push(meta.token, changes);
        pushed += Number.isInteger(res.applied) && res.applied > 0 ? res.applied : 0;
        const outcome = await this._applyPushResponse(sent, res);
        conflicts += outcome.conflicts;
      }

      // --- d. pull loop until hasMore is false, advancing the cursor per page
      let pages = 0;
      for (;;) {
        pages++;
        if (pages > this.maxPullPages) throw new Error('同步分页次数过多，已暂停本次同步');
        const meta = await this.storage.getMeta();
        const since = Number.isInteger(meta.cursor) && meta.cursor >= 0 ? meta.cursor : 0;
        const res = await this._apiFor(meta).pull(meta.token, since, this.pullLimit);
        pulled += await this._applyPullPage(res);
        const rawCursor = res && Number.isInteger(res.cursor) && res.cursor >= 0 ? res.cursor : since;
        // A cursor must never move backwards; a response that omits it keeps `since`.
        const nextCursor = Math.max(since, rawCursor);
        const after = await this.storage.getMeta();
        after.cursor = nextCursor;
        after.lastSyncAt = Math.floor(this.now());
        after.needsLogin = false;
        await this.storage.setMeta(after);
        if (!res || !res.hasMore) break;
        if (nextCursor <= since) throw new Error('同步游标没有前进，已停止拉取');
      }

      const done = await this.storage.getMeta();
      done.lastSyncAt = Math.floor(this.now());
      done.needsLogin = false;
      await this.storage.setMeta(done);
      const message = conflicts > 0 ? `${conflicts} 条冲突已采用云端版本` : '同步完成';
      this._setState({
        status: 'synced',
        message,
        lastSyncAt: done.lastSyncAt,
        username: done.username,
        serverUrl: done.serverUrl || '',
        authRequired: false,
      });
      return {
        ok: true,
        pushed,
        pulled,
        conflicts,
        message,
        cursor: done.cursor,
        lastSyncAt: done.lastSyncAt,
      };
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        // Keep local data and dirty flags; only flag the session as needing login.
        const meta = await this.storage.getMeta();
        meta.needsLogin = true;
        await this.storage.setMeta(meta);
        const message = '登录已失效，请重新登录（本地数据已保留）';
        this._setState({
          status: 'authRequired',
          message,
          authRequired: true,
          username: meta.username || null,
          serverUrl: meta.serverUrl || '',
          lastSyncAt: meta.lastSyncAt || 0,
        });
        return {
          ok: false,
          pushed,
          pulled,
          conflicts,
          message,
          authRequired: true,
          error: { status: 401, code: 'unauthorized' },
        };
      }
      const message = syncErrorMessage(err);
      this._setState({ status: 'error', message, authRequired: false });
      return {
        ok: false,
        pushed,
        pulled,
        conflicts,
        message,
        error: { status: err && err.status ? err.status : 0, code: err && err.code ? err.code : 'sync_error' },
      };
    }
  }

  /**
   * Build one push payload from the dirty map: live records are re-read from
   * the local store (latest state), deletes become bare tombstones.
   * Returns { changes, sent, count } where `sent` snapshots each sent entry so
   * we can tell whether the local dirty state changed while the request flew.
   */
  async _buildPushBatch(meta) {
    const changes = { notes: [], pages: [], sources: [], topics: [] };
    const sent = { notes: {}, pages: {}, sources: {}, topics: {} };
    let count = 0;
    outer: for (const kind of KINDS) {
      const dirty = meta.dirty[kind] || {};
      const keys = Object.keys(dirty).sort();
      for (const key of keys) {
        if (count >= this.pushLimit) break outer;
        const entry = dirty[key];
        let wire;
        if (entry.deleted) {
          wire = buildTombstone(kind, key, entry.updatedAt);
        } else {
          const rec = await this.storage.get(kind, key);
          if (!rec) {
            // Record vanished underneath the dirty flag: send a tombstone rather than nothing.
            wire = buildTombstone(kind, key, entry.updatedAt);
          } else {
            wire = serializeRecord(kind, rec);
          }
        }
        changes[kind].push(wire);
        sent[kind][key] = { deleted: wire.deleted === true, updatedAt: wire.updatedAt };
        count++;
      }
    }
    return { changes, sent, count };
  }

  /**
   * True when the local record (or tombstone) is still exactly what we sent —
   * i.e. nothing was edited/deleted locally while the push was in flight.
   */
  async _sentStillMatches(kind, key, current, snapshot) {
    if (snapshot.deleted) {
      if (current.deleted) return current.updatedAt === snapshot.updatedAt;
      // A dirty "live" entry whose local record vanished (removed underneath the
      // engine) is sent as a tombstone. It stays cleared only while nothing
      // recreated the record at the same or a newer timestamp.
      if (current.updatedAt !== snapshot.updatedAt) return false;
      return !(await this.storage.get(kind, key));
    }
    if (current.deleted) return false; // deleted locally while the push was in flight
    const rec = await this.storage.get(kind, key);
    if (!rec || rec.deleted === true) return false;
    return effectiveUpdatedAt(kind, rec) === snapshot.updatedAt;
  }

  /** Handle push response: server copies win conflicts; accepted records lose dirty. */
  async _applyPushResponse(sent, res) {
    const conflictsObj = res && res.conflicts && typeof res.conflicts === 'object' ? res.conflicts : {};
    let conflictCount = 0;
    const conflictKeys = new Set();

    for (const kind of KINDS) {
      const list = Array.isArray(conflictsObj[kind]) ? conflictsObj[kind] : [];
      for (const serverRec of list) {
        const field = KEY_FIELD[kind];
        const key = serverRec && typeof serverRec[field] === 'string' ? serverRec[field] : undefined;
        if (key === undefined || !sent[kind][key]) continue; // not one of ours
        conflictKeys.add(kind + SEP + key);
        conflictCount++;
        const meta = await this.storage.getMeta();
        const current = meta.dirty[kind] ? meta.dirty[kind][key] : undefined;
        if (!current) continue;
        const snapshot = sent[kind][key];
        const unchanged = await this._sentStillMatches(kind, key, current, snapshot);
        if (unchanged) {
          // Apply the server's winning copy locally, then clear the dirty flag.
          let normalized;
          try {
            normalized = normalizeRecord(kind, serverRec);
          } catch {
            continue;
          }
          if (normalized.deleted === true) await this.storage.remove(kind, key);
          else await this.storage.put(kind, normalized);
          delete meta.dirty[kind][key];
          await this.storage.setMeta(meta);
        }
        // If the local record was edited again while the push was in flight, keep
        // that newer edit dirty; it is pushed on the next sync.
      }
    }

    // Clear dirty flags for every sent record accepted by the server.
    const meta = await this.storage.getMeta();
    let changed = false;
    for (const kind of KINDS) {
      for (const [key, snapshot] of Object.entries(sent[kind])) {
        if (conflictKeys.has(kind + SEP + key)) continue;
        const current = meta.dirty[kind] ? meta.dirty[kind][key] : undefined;
        if (!current) continue;
        if (await this._sentStillMatches(kind, key, current, snapshot)) {
          delete meta.dirty[kind][key];
          changed = true;
        }
      }
    }
    if (changed) await this.storage.setMeta(meta);
    return { conflicts: conflictCount };
  }

  /**
   * Apply one pull page locally (upsert, or delete for tombstones). Never marks
   * records dirty. A concurrently edited local record that is strictly newer
   * than the remote copy is kept (it stays dirty and pushes next round).
   */
  async _applyPullPage(res) {
    if (!res || typeof res !== 'object') return 0;
    const meta = await this.storage.getMeta();
    let metaChanged = false;
    let applied = 0;
    for (const kind of KINDS) {
      const list = Array.isArray(res[kind]) ? res[kind] : [];
      for (const raw of list) {
        let key;
        try {
          key = recordKey(kind, raw);
        } catch {
          continue;
        }
        if (typeof key !== 'string' || key.length === 0) continue;
        if (!raw || !Number.isInteger(raw.updatedAt) || raw.updatedAt < 0) continue;
        const dirtyEntry = meta.dirty[kind] ? meta.dirty[kind][key] : undefined;
        if (dirtyEntry && dirtyEntry.updatedAt > raw.updatedAt) continue; // local edit is newer
        const normalized = normalizeRecord(kind, raw);
        if (normalized.deleted === true) await this.storage.remove(kind, key);
        else await this.storage.put(kind, normalized);
        if (dirtyEntry) {
          delete meta.dirty[kind][key];
          metaChanged = true;
        }
        applied++;
      }
    }
    if (metaChanged) await this.storage.setMeta(meta);
    return applied;
  }
}

export { KINDS, KEY_FIELD };
