// Browser storage selection for the web client:
//   1. IndexedDB (one database per server+account namespace)
//   2. localStorage (fallback when IndexedDB is unavailable/blocked)
//   3. a clear error when neither works (private mode etc.)

import { IdbStorage } from './idb-store.js';
import { LocalStorageStorage } from './storage.js';

/**
 * Open the best available storage for a namespace.
 * @returns {Promise<{storage: object, kind: 'indexeddb'|'localstorage', namespace: string}>}
 */
export async function openBrowserStorage(namespace, { indexedDB, localStorage } = {}) {
  const idb = indexedDB !== undefined ? indexedDB : globalThis.indexedDB;
  const ls = localStorage !== undefined ? localStorage : safeLocalStorage();
  let idbError = null;

  if (idb) {
    try {
      const storage = await IdbStorage.open(namespace, idb);
      return { storage, kind: 'indexeddb', namespace };
    } catch (err) {
      idbError = err;
    }
  }

  if (ls) {
    try {
      const storage = new LocalStorageStorage({ localStorage: ls, namespace });
      return { storage, kind: 'localstorage', namespace };
    } catch (err) {
      throw new Error(
        `无法打开本地存储（IndexedDB 与 localStorage 均不可用）：${(err && err.message) || err}` +
          (idbError ? `；IndexedDB 错误：${idbError.message || idbError}` : '')
      );
    }
  }

  throw new Error(
    '浏览器不支持或已禁用本地存储（IndexedDB 与 localStorage 均不可用），无法保存笔记。' +
      (idbError ? `（IndexedDB：${idbError.message || idbError}）` : '')
  );
}

function safeLocalStorage() {
  try {
    return globalThis.localStorage || null;
  } catch {
    return null;
  }
}
