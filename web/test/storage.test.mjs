import test from 'node:test';
import assert from 'node:assert/strict';
import {
  NS_PREFIX, defaultMeta, emptyDirty, clone, hydrateMeta, serverKey,
  namespaceFor, guestNamespaceFor, isGuestNamespace, dbNameFor,
  MemoryStorage, LocalStorageStorage,
} from '../src/storage.js';

function fakeLS() {
  const map = new Map();
  return {
    _map: map,
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => { map.set(k, String(v)); },
    removeItem: (k) => { map.delete(k); },
  };
}

const NOTE = { id: 'n1', title: 'T', content: 'C', tags: [], updatedAt: 100, deleted: false };

test('namespaceFor separates accounts and servers, and is case-insensitive on username', () => {
  const a = namespaceFor('', 'alice');
  const b = namespaceFor('', 'bob');
  assert.notEqual(a, b);
  assert.equal(namespaceFor('', 'Alice'), a);
  assert.equal(namespaceFor('', ' alice '), a);
  const otherServer = namespaceFor('http://other:9000', 'alice');
  assert.notEqual(otherServer, a);
  assert.equal(namespaceFor('http://other:9000/', 'alice'), otherServer);
  assert.equal(namespaceFor('http://other:9000', 'ALICE'), otherServer);
  assert.equal(namespaceFor('', 'alice'), 'acct@alice@same-origin');
  assert.equal(namespaceFor('http://localhost:8787', 'alice'), 'acct@alice@http://localhost:8787');
});

test('guest namespace, isGuestNamespace and dbNameFor', () => {
  const guest = guestNamespaceFor('');
  assert.equal(guest, 'guest@same-origin');
  assert.equal(isGuestNamespace(guest), true);
  assert.equal(isGuestNamespace(namespaceFor('', 'alice')), false);
  assert.equal(isGuestNamespace(null), false);
  assert.notEqual(guest, namespaceFor('', 'guest'));
  assert.equal(dbNameFor('x@y'), `${NS_PREFIX}x@y`);
  assert.equal(dbNameFor('x@y'), 'plume-cloud::x@y');
});

test('serverKey maps empty serverUrl to same-origin and strips trailing slashes', () => {
  assert.equal(serverKey(''), 'same-origin');
  assert.equal(serverKey(undefined), 'same-origin');
  assert.equal(serverKey('  '), 'same-origin');
  assert.equal(serverKey('/'), 'same-origin');
  assert.equal(serverKey('http://Example.COM:80///'), 'http://example.com:80');
  assert.equal(serverKey(null), 'same-origin');
  assert.notEqual(serverKey('http://a'), serverKey('http://b'));
});

test('defaultMeta and hydrateMeta repair missing or malformed fields', () => {
  const m = defaultMeta();
  assert.equal(m.token, null);
  assert.equal(m.username, null);
  assert.equal(m.cursor, 0);
  assert.equal(m.lastSyncAt, 0);
  assert.equal(m.needsLogin, false);
  assert.deepEqual(m.dirty, { notes: {}, pages: {}, sources: {}, topics: {} });

  const hydrated = hydrateMeta({ token: 't', username: 'alice', cursor: -5, dirty: { notes: { n1: { deleted: true, updatedAt: 50 } }, bogus: { x: {} } }, lastSyncAt: 'x', needsLogin: 1 });
  assert.equal(hydrated.token, 't');
  assert.equal(hydrated.username, 'alice');
  assert.equal(hydrated.cursor, 0);
  assert.equal(hydrated.lastSyncAt, 0);
  assert.equal(hydrated.needsLogin, true);
  assert.deepEqual(hydrated.dirty.notes, { n1: { deleted: true, updatedAt: 50 } });
  assert.deepEqual(hydrated.dirty.pages, {});
  assert.equal('bogus' in hydrated.dirty, false);
  // dropping invalid dirty entries
  const h2 = hydrateMeta({ dirty: { notes: { good: { deleted: false, updatedAt: 1 }, bad: { deleted: 'no', updatedAt: 1 }, bad2: null } } });
  assert.deepEqual(Object.keys(h2.dirty.notes), ['good']);
  assert.deepEqual(hydrateMeta(null), defaultMeta());
  assert.deepEqual(hydrateMeta('junk'), defaultMeta());
});

test('emptyDirty returns independent maps', () => {
  const a = emptyDirty();
  const b = emptyDirty();
  a.notes.x = { deleted: false, updatedAt: 1 };
  assert.deepEqual(b.notes, {});
});

test('clone deep-copies plain data', () => {
  const src = { a: 1, b: [1, { c: 2 }], d: { e: 3 } };
  const copy = clone(src);
  assert.deepEqual(copy, src);
  copy.b[1].c = 99;
  assert.equal(src.b[1].c, 2);
});

test('MemoryStorage: put/get/getAll/remove/count/metadata', async () => {
  const s = new MemoryStorage();
  await s.put('notes', NOTE);
  await s.put('notes', { ...NOTE, id: 'n2', updatedAt: 101 });
  assert.deepEqual(await s.get('notes', 'n1'), NOTE);
  assert.equal(await s.get('notes', 'nope'), null);
  assert.equal(await s.count('notes'), 2);
  assert.deepEqual((await s.getAll('notes')).map((n) => n.id).sort(), ['n1', 'n2']);
  await s.remove('notes', 'n1');
  assert.equal(await s.get('notes', 'n1'), null);
  assert.equal(await s.count('notes'), 1);
  const m = await s.getMeta();
  m.cursor = 42;
  assert.equal((await s.getMeta()).cursor, 0, 'returned meta must be a defensive copy');
  await s.setMeta({ ...m, token: 'tok', cursor: 42 });
  assert.equal((await s.getMeta()).cursor, 42);
  assert.equal((await s.getMeta()).token, 'tok');
});

test('MemoryStorage: clearData keeps meta; clearAll resets everything', async () => {
  const s = new MemoryStorage();
  await s.put('notes', NOTE);
  await s.setMeta({ ...(await s.getMeta()), token: 'tok', cursor: 9 });
  await s.clearData();
  assert.equal(await s.count('notes'), 0);
  assert.equal((await s.getMeta()).token, 'tok');
  await s.put('notes', NOTE);
  await s.clearAll();
  assert.equal(await s.count('notes'), 0);
  assert.equal((await s.getMeta()).token, null);
  assert.equal((await s.getMeta()).cursor, 0);
});

test('MemoryStorage constructor hydrates initial meta', async () => {
  const s = new MemoryStorage({ token: 'abc', username: 'alice', cursor: 7 });
  const m = await s.getMeta();
  assert.equal(m.token, 'abc');
  assert.equal(m.cursor, 7);
});

test('MemoryStorage ignores unknown kinds gracefully', async () => {
  const s = new MemoryStorage();
  assert.equal(await s.get('bogus', 'x'), null);
  assert.deepEqual(await s.getAll('bogus'), []);
});

test('LocalStorageStorage persists across instances and survives reload', async () => {
  const ls = fakeLS();
  const ns = namespaceFor('', 'alice');
  const s1 = new LocalStorageStorage({ localStorage: ls, namespace: ns });
  await s1.put('notes', NOTE);
  await s1.put('pages', { path: 'a/b.md', title: 'P', description: '', date: '', tags: [], body: 'B', hasFrontmatter: false, topicId: null, updatedAt: 5, deleted: false });
  await s1.setMeta({ ...(await s1.getMeta()), token: 'tok', cursor: 12, dirty: { notes: { n1: { deleted: false, updatedAt: 100 } }, pages: {}, sources: {}, topics: {} } });
  assert.equal(ls._map.size, 1);
  assert.ok([...ls._map.keys()][0].includes(ns));

  const s2 = new LocalStorageStorage({ localStorage: ls, namespace: ns });
  assert.deepEqual(await s2.get('notes', 'n1'), NOTE);
  assert.equal((await s2.get('pages', 'a/b.md')).title, 'P');
  assert.equal((await s2.getMeta()).cursor, 12);
  assert.equal((await s2.getMeta()).token, 'tok');
  assert.deepEqual((await s2.getMeta()).dirty.notes.n1, { deleted: false, updatedAt: 100 });

  await s2.remove('notes', 'n1');
  const s3 = new LocalStorageStorage({ localStorage: ls, namespace: ns });
  assert.equal(await s3.get('notes', 'n1'), null);
  assert.equal((await s3.getMeta()).cursor, 12);
});

test('LocalStorageStorage keeps namespaces isolated in the same localStorage', async () => {
  const ls = fakeLS();
  const alice = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('', 'alice') });
  const bob = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('', 'bob') });
  await alice.put('notes', { ...NOTE, id: 'a-note' });
  await bob.put('notes', { ...NOTE, id: 'b-note' });
  await alice.setMeta({ ...(await alice.getMeta()), token: 'alice-token', cursor: 1 });
  await bob.setMeta({ ...(await bob.getMeta()), token: 'bob-token', cursor: 2 });
  assert.equal(ls._map.size, 2);

  const alice2 = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('', 'alice') });
  const bob2 = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('', 'bob') });
  assert.equal(await alice2.get('notes', 'b-note'), null);
  assert.equal(await bob2.get('notes', 'a-note'), null);
  assert.equal((await alice2.getMeta()).token, 'alice-token');
  assert.equal((await bob2.getMeta()).token, 'bob-token');
  assert.equal((await alice2.getAll('notes')).length, 1);
  assert.equal((await bob2.getAll('notes')).length, 1);
  assert.equal(await alice2.count('notes'), 1);
});

test('LocalStorageStorage reports a clear error when quota is exceeded', async () => {
  const ls = fakeLS();
  const s = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('', 'alice') });
  ls.setItem = () => { const e = new Error('QuotaExceededError'); e.name = 'QuotaExceededError'; throw e; };
  await assert.rejects(() => s.put('notes', NOTE), (err) => /本地存储空间已满|最近的更改可能没有保存/.test(err.message));
  assert.equal((await s.getMeta()).cursor, 0);
});

test('LocalStorageStorage ignores a corrupt stored blob instead of crashing', () => {
  const ls = fakeLS();
  ls.setItem(`${NS_PREFIX}acct@alice@same-origin`, '{not json');
  const s = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('', 'alice') });
  assert.equal(s.meta.cursor, 0);
});

test('LocalStorageStorage requires localStorage', () => {
  assert.throws(() => new LocalStorageStorage({ localStorage: null, namespace: 'x' }), /localStorage 不可用/);
});
