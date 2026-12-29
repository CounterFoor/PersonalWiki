// Storage abstraction for the Plume web client.
// Pure ESM, no DOM globals at import time: Node tests use MemoryStorage,
// browsers use IdbStorage (src/idb-store.js) or LocalStorageStorage as fallback.

import { KINDS, recordKey } from './records.js';

export const META_KEY = 'meta';
export const NS_PREFIX = 'plume-cloud::';

export function emptyDirty() {
  return { notes: {}, pages: {}, sources: {}, topics: {} };
}

export function defaultMeta() {
  return {
    token: null,
    username: null,
    userId: null,
    serverUrl: '',
    cursor: 0,
    dirty: emptyDirty(),
    lastSyncAt: 0,
    needsLogin: false,
  };
}

export function clone(value) {
  if (value === undefined) return undefined;
  if (typeof structuredClone === 'function') return structuredClone(value);
  return JSON.parse(JSON.stringify(value));
}

/** Merge a possibly partial meta object with defaults (and repair dirty). */
export function hydrateMeta(raw) {
  const base = defaultMeta();
  if (raw && typeof raw === 'object') {
    Object.assign(base, raw);
  }
  const dirty = emptyDirty();
  if (raw && raw.dirty && typeof raw.dirty === 'object') {
    for (const kind of KINDS) {
      const src = raw.dirty[kind];
      if (src && typeof src === 'object') {
        for (const [key, entry] of Object.entries(src)) {
          if (entry && typeof entry.deleted === 'boolean' && Number.isFinite(entry.updatedAt) && entry.updatedAt >= 0) {
            dirty[kind][key] = { deleted: entry.deleted, updatedAt: Math.floor(entry.updatedAt) };
          }
        }
      }
    }
  }
  base.dirty = dirty;
  base.cursor = Number.isInteger(base.cursor) && base.cursor >= 0 ? base.cursor : 0;
  base.lastSyncAt = Number.isFinite(base.lastSyncAt) ? base.lastSyncAt : 0;
  base.needsLogin = !!base.needsLogin;
  return base;
}

/** Server URL key used in DB names: same-origin is a single stable bucket. */
export function serverKey(serverUrl) {
  const s = String(serverUrl ?? '').trim().replace(/\/+$/, '');
  return s === '' ? 'same-origin' : s.toLowerCase();
}

/** Namespace for one (server, username) pair — separate local data per account. */
export function namespaceFor(serverUrl, username) {
  const user = String(username ?? '').trim().toLowerCase() || 'anonymous';
  return `acct@${user}@${serverKey(serverUrl)}`;
}

/** Namespace used while nobody is signed in (offline/guest workspace). */
export function guestNamespaceFor(serverUrl) {
  return `guest@${serverKey(serverUrl)}`;
}

export function isGuestNamespace(namespace) {
  return typeof namespace === 'string' && namespace.startsWith('guest@');
}

export function dbNameFor(namespace) {
  return NS_PREFIX + namespace;
}

class BaseStorage {
  constructor() {
    this.kinds = {};
    for (const kind of KINDS) this.kinds[kind] = new Map();
    this.meta = defaultMeta();
  }

  async get(kind, key) {
    const value = this.kinds[kind]?.get(key);
    return value === undefined ? null : clone(value);
  }

  async put(kind, record) {
    const key = recordKey(kind, record);
    this.kinds[kind].set(key, clone(record));
  }

  async remove(kind, key) {
    this.kinds[kind].delete(key);
  }

  async getAll(kind) {
    const map = this.kinds[kind];
    return map ? [...map.values()].map(clone) : [];
  }

  async count(kind) {
    const map = this.kinds[kind];
    return map ? map.size : 0;
  }

  async getMeta() {
    return clone(this.meta);
  }

  async clearData() {
    for (const kind of KINDS) this.kinds[kind].clear();
  }

  async clearAll() {
    await this.clearData();
    this.meta = defaultMeta();
  }

  close() {}
}

/** In-memory storage: used by Node tests and as the last-resort browser fallback. */
export class MemoryStorage extends BaseStorage {
  constructor(initialMeta) {
    super();
    if (initialMeta) this.meta = hydrateMeta(initialMeta);
  }

  async setMeta(meta) {
    this.meta = hydrateMeta(clone(meta));
  }
}

/**
 * localStorage-backed fallback with the same async API as IdbStorage.
 * Everything for one namespace lives under a single key as a JSON blob.
 * Throws a clear error when the quota is exceeded.
 */
export class LocalStorageStorage extends BaseStorage {
  constructor({ localStorage: ls, namespace }) {
    super();
    if (!ls) throw new Error('localStorage 不可用');
    this.ls = ls;
    this.namespace = namespace;
    this.key = NS_PREFIX + namespace;
    this._load();
  }

  _load() {
    let raw = null;
    try {
      raw = this.ls.getItem(this.key);
    } catch {
      throw new Error('浏览器拒绝了本地存储访问（可能处于隐私模式）');
    }
    if (!raw) return;
    try {
      const data = JSON.parse(raw);
      for (const kind of KINDS) {
        const list = Array.isArray(data[kind]) ? data[kind] : [];
        for (const rec of list) {
          const key = recordKey(kind, rec);
          if (key !== undefined) this.kinds[kind].set(key, rec);
        }
      }
      if (data.meta) this.meta = hydrateMeta(data.meta);
    } catch {
      // Corrupt blob: start clean rather than crashing the app.
    }
  }

  _persist() {
    const data = { meta: this.meta };
    for (const kind of KINDS) data[kind] = [...this.kinds[kind].values()];
    try {
      this.ls.setItem(this.key, JSON.stringify(data));
    } catch (err) {
      const e = new Error('本地存储空间已满或不可用，最近的更改可能没有保存');
      e.cause = err;
      throw e;
    }
  }

  async put(kind, record) {
    await super.put(kind, record);
    this._persist();
  }

  async remove(kind, key) {
    await super.remove(kind, key);
    this._persist();
  }

  async setMeta(meta) {
    this.meta = hydrateMeta(clone(meta));
    this._persist();
  }

  async clearData() {
    await super.clearData();
    this._persist();
  }

  async clearAll() {
    await super.clearAll();
    this._persist();
  }
}

export { BaseStorage };
