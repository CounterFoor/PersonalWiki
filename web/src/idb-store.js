// Plume Web — IndexedDB storage adapter.
// Browser-only. Safe to import in Node: no IndexedDB access happens at import time.
//
// One IDB database per namespace: `plume-cloud::<namespace>`, with object stores
// `notes` (keyPath id), `pages` (keyPath path), `sources` (keyPath id),
// `topics` (keyPath id) and `meta` (single row, keyPath 'key').

import { KINDS } from './records.js';
import { dbNameFor, hydrateMeta, defaultMeta } from './storage.js';

const STORES = {
  notes: 'id',
  pages: 'path',
  sources: 'id',
  topics: 'id',
};

function requestToPromise(request) {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('IndexedDB 操作失败'));
  });
}

function txDone(tx) {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error || new Error('IndexedDB 事务失败'));
    tx.onabort = () => reject(tx.error || new Error('IndexedDB 事务被中止'));
  });
}

export class IdbStorage {
  constructor(db) {
    this.db = db;
    this.closed = false;
  }

  /** Open (or create) the database for a namespace. */
  static open(namespace, idb = globalThis.indexedDB) {
    if (!idb) return Promise.reject(new Error('IndexedDB 不可用'));
    const name = dbNameFor(namespace);
    return new Promise((resolve, reject) => {
      let request;
      try {
        request = idb.open(name, 1);
      } catch (err) {
        reject(err);
        return;
      }
      request.onupgradeneeded = () => {
        const db = request.result;
        for (const [store, keyPath] of Object.entries(STORES)) {
          if (!db.objectStoreNames.contains(store)) db.createObjectStore(store, { keyPath });
        }
        if (!db.objectStoreNames.contains('meta')) db.createObjectStore('meta', { keyPath: 'key' });
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error || new Error('无法打开本地数据库'));
      request.onblocked = () => reject(new Error('本地数据库被其他标签页占用，请关闭其他标签页后重试'));
    }).then((db) => {
      db.onversionchange = () => {
        try { db.close(); } catch { /* ignore */ }
      };
      return new IdbStorage(db);
    });
  }

  _store(kind, mode = 'readonly') {
    return this.db.transaction(kind, mode).objectStore(kind);
  }

  async get(kind, key) {
    const result = await requestToPromise(this._store(kind).get(key));
    return result === undefined ? null : result;
  }

  async put(kind, record) {
    const tx = this.db.transaction(kind, 'readwrite');
    tx.objectStore(kind).put(record);
    await txDone(tx);
  }

  async remove(kind, key) {
    const tx = this.db.transaction(kind, 'readwrite');
    tx.objectStore(kind).delete(key);
    await txDone(tx);
  }

  async getAll(kind) {
    const result = await requestToPromise(this._store(kind).getAll());
    return result || [];
  }

  async count(kind) {
    return requestToPromise(this._store(kind).count());
  }

  async getMeta() {
    const row = await requestToPromise(this._store('meta').get('meta'));
    return hydrateMeta(row ? row.value : undefined);
  }

  async setMeta(meta) {
    const tx = this.db.transaction('meta', 'readwrite');
    tx.objectStore('meta').put({ key: 'meta', value: hydrateMeta(meta) });
    await txDone(tx);
  }

  async clearData() {
    for (const kind of KINDS) {
      const tx = this.db.transaction(kind, 'readwrite');
      tx.objectStore(kind).clear();
      await txDone(tx);
    }
  }

  async clearAll() {
    await this.clearData();
    const tx = this.db.transaction('meta', 'readwrite');
    tx.objectStore('meta').clear();
    await txDone(tx);
  }

  close() {
    if (this.closed) return;
    this.closed = true;
    try { this.db.close(); } catch { /* ignore */ }
  }
}

export { defaultMeta };
