import test from 'node:test';
import assert from 'node:assert/strict';
import { SyncEngine, generateId } from '../src/sync-engine.js';
import { MemoryStorage, defaultMeta, namespaceFor } from '../src/storage.js';
import { ApiClient } from '../src/api.js';
import { FakeServer, sleep } from './helpers.mjs';

const enc = new TextEncoder();

function note(id, over = {}, more = {}) {
  return { id, title: `Note ${id}`, content: `body ${id}`, tags: ['t1'], updatedAt: 100, deleted: false, ...over, ...more };
}
function page(path, over = {}, more = {}) {
  return { path, title: `Page ${path}`, description: '', date: '', tags: [], body: 'body', hasFrontmatter: false, topicId: null, updatedAt: 100, deleted: false, ...over, ...more };
}
function source(id, over = {}, more = {}) {
  return { id, filename: `${id}.pdf`, fileType: 'pdf', pageCount: 3, content: 'raw', annotationsText: '', tags: [], updatedAt: 100, deleted: false, ...over, ...more };
}
function topic(id, over = {}, more = {}) {
  return { id, name: `Topic ${id}`, description: '', createdAt: 100, lastUsedAt: 100, updatedAt: 100, deleted: false, ...over, ...more };
}

let clock = 10_000;
function makeEngine({ server, storage, ...opts } = {}) {
  server = server || new FakeServer();
  storage = storage || new MemoryStorage();
  const engine = new SyncEngine({
    storage,
    fetchImpl: server.fetch,
    now: () => clock,
    ...opts,
  });
  return { server, storage, engine };
}

async function signIn(server, storage, username = 'alice', password = 'password123') {
  server.addUser(username, password);
  const token = server.issueToken(username);
  const meta = await storage.getMeta();
  meta.token = token;
  meta.username = username;
  meta.serverUrl = '';
  await storage.setMeta(meta);
  return token;
}

test('generateId returns unique ids', () => {
  const ids = new Set(Array.from({ length: 50 }, () => generateId()));
  assert.equal(ids.size, 50);
  for (const id of ids) assert.equal(typeof id, 'string');
});

test('syncNow without a token: 未登录, no network requests', async () => {
  const { server, engine } = makeEngine();
  const res = await engine.syncNow();
  assert.equal(res.ok, false);
  assert.equal(res.message, '未登录');
  assert.equal(res.pushed, 0);
  assert.equal(res.pulled, 0);
  assert.equal(res.conflicts, 0);
  assert.equal(server.calls.length, 0);
  assert.equal(engine.getState().status, 'signedOut');
  assert.equal(engine.getState().message, '未登录');
});

test('saveLocal writes locally first and marks dirty; sync pushes the live record and clears dirty', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);

  const saved = await engine.saveLocal('notes', note('n1'), { updatedAt: 500 });
  assert.equal(saved.updatedAt, 500);
  assert.deepEqual(await storage.get('notes', 'n1'), note('n1', { updatedAt: 500 }));
  let meta = await storage.getMeta();
  assert.deepEqual(meta.dirty.notes.n1, { deleted: false, updatedAt: 500 });
  assert.equal(server.get('notes', 'n1'), null, 'nothing is sent before syncNow');

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 1);
  assert.equal(res.pulled, 1); // the pull returns the record we just pushed
  assert.equal(res.conflicts, 0);
  assert.equal(res.message, '同步完成');

  const wire = server.lastPushBody.changes.notes[0];
  assert.deepEqual(wire, { id: 'n1', title: 'Note n1', content: 'body n1', tags: ['t1'], updatedAt: 500, deleted: false });
  assert.equal('seq' in wire, false);

  const remote = server.get('notes', 'n1');
  assert.equal(remote.title, 'Note n1');
  assert.equal(remote.updatedAt, 500);
  assert.equal(remote.deleted, false);

  meta = await storage.getMeta();
  assert.deepEqual(meta.dirty.notes, {});
  assert.equal(meta.dirty.pages && Object.keys(meta.dirty.pages).length, 0);
  assert.equal(meta.cursor, 1);
  assert.equal(meta.lastSyncAt, clock);
  assert.equal(engine.getState().status, 'synced');
  assert.equal(engine.getState().lastSyncAt, clock);
  // pull after push returns our own record; applying it must not mark dirty
  assert.equal(res.pulled, 1);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
});

test('push payload is built from the latest local store record, not a stale dirty snapshot', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  // Record was edited directly in the store after the dirty flag was set.
  await storage.put('notes', note('n1', { title: 'old', updatedAt: 100 }));
  const meta = await storage.getMeta();
  meta.dirty.notes.n1 = { deleted: false, updatedAt: 100 };
  await storage.setMeta(meta);
  await storage.put('notes', note('n1', { title: 'latest local title', updatedAt: 150 }));

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 1);
  const wire = server.lastPushBody.changes.notes[0];
  assert.equal(wire.title, 'latest local title');
  assert.equal(wire.updatedAt, 150);
  assert.equal(server.get('notes', 'n1').title, 'latest local title');
  assert.deepEqual((await storage.getMeta()).dirty.notes, {}, 'dirty cleared once the live record was accepted');
});

test('push payload reads every dirty kind and omits records that are not dirty', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 200 });
  await engine.saveLocal('pages', page('concepts/a.md'), { updatedAt: 201 });
  await engine.saveLocal('sources', source('s1'), { updatedAt: 202 });
  await engine.saveLocal('topics', topic('tp1'), { updatedAt: 203 });
  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 4);
  const body = server.lastPushBody;
  assert.equal(body.changes.notes.length, 1);
  assert.equal(body.changes.pages.length, 1);
  assert.equal(body.changes.sources.length, 1);
  assert.equal(body.changes.topics.length, 1);
  assert.deepEqual(Object.keys(body.changes.pages[0]).sort(), ['body', 'date', 'deleted', 'description', 'hasFrontmatter', 'path', 'tags', 'title', 'topicId', 'updatedAt']);
  assert.deepEqual(Object.keys(body.changes.sources[0]).sort(), ['annotationsText', 'content', 'deleted', 'fileType', 'filename', 'id', 'pageCount', 'tags', 'updatedAt']);
  assert.deepEqual(Object.keys(body.changes.topics[0]).sort(), ['createdAt', 'deleted', 'description', 'id', 'lastUsedAt', 'name', 'updatedAt']);
  const meta = await storage.getMeta();
  for (const kind of ['notes', 'pages', 'sources', 'topics']) assert.deepEqual(meta.dirty[kind], {});
  assert.equal(server.get('notes', 'n1').title, 'Note n1');
  assert.equal(server.get('pages', 'concepts/a.md').path, 'concepts/a.md');
  assert.equal(server.get('sources', 's1').filename, 's1.pdf');
  assert.equal(server.get('topics', 'tp1').name, 'Topic tp1');
});

test('deleteLocal removes the record locally and pushes a bare tombstone (no live fields)', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });
  await engine.syncNow();
  const before = (await storage.getMeta()).cursor;

  const tomb = await engine.deleteLocal('notes', 'n1', { updatedAt: 200 });
  assert.deepEqual(tomb, { deleted: true, updatedAt: 200 });
  assert.equal(await storage.get('notes', 'n1'), null);
  const meta = await storage.getMeta();
  assert.deepEqual(meta.dirty.notes.n1, { deleted: true, updatedAt: 200 });

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 1);
  const wire = server.lastPushBody.changes.notes[0];
  assert.deepEqual(wire, { id: 'n1', updatedAt: 200, deleted: true });
  assert.deepEqual(Object.keys(wire).sort(), ['deleted', 'id', 'updatedAt']);
  const remote = server.get('notes', 'n1');
  assert.equal(remote.deleted, true);
  assert.equal(remote.updatedAt, 200);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
  assert.ok((await storage.getMeta()).cursor > before);
  assert.equal(await storage.get('notes', 'n1'), null, 'tombstone pulled back must not resurrect the record');
});

test('conflict: server copy wins locally, dirty is cleared, conflicts counted and reported', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1', { title: 'base' }), { updatedAt: 100 });
  const first = await engine.syncNow();
  assert.equal(first.ok, true);

  // Another client pushes a newer version of the same note.
  server.seed('notes', note('n1', { title: 'server wins', content: 'from other device' }, { updatedAt: 300 }));
  // Local edits the stale copy.
  await engine.saveLocal('notes', note('n1', { title: 'stale local edit' }), { updatedAt: 200 });

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.conflicts, 1);
  assert.equal(res.message, '1 条冲突已采用云端版本');
  const local = await storage.get('notes', 'n1');
  assert.equal(local.title, 'server wins');
  assert.equal(local.content, 'from other device');
  assert.equal(local.updatedAt, 300);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
  assert.equal(server.get('notes', 'n1').title, 'server wins');
  assert.equal(engine.getState().message, '1 条冲突已采用云端版本');
});

test('conflict with a server tombstone: local copy is removed and dirty cleared', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });
  await engine.syncNow();
  server.seed('notes', { id: 'n1', updatedAt: 400, deleted: true });
  await engine.saveLocal('notes', note('n1', { title: 'still here' }), { updatedAt: 200 });

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.conflicts, 1);
  assert.equal(res.pushed, 0);
  assert.equal(await storage.get('notes', 'n1'), null);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
  assert.equal(server.get('notes', 'n1').deleted, true);
  assert.equal(server.get('notes', 'n1').updatedAt, 400);
});

test('equal-timestamp conflict with different content: server copy wins', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('pages', page('a.md', { title: 'local' }), { updatedAt: 500 });
  await engine.syncNow();
  server.seed('pages', page('a.md', { title: 'server' }, { updatedAt: 500 }));
  await engine.saveLocal('pages', page('a.md', { title: 'local 2' }), { updatedAt: 600 });
  // Force the same timestamp the server holds.
  const meta = await storage.getMeta();
  meta.dirty.pages['a.md'] = { deleted: false, updatedAt: 500 };
  await storage.setMeta(meta);
  await storage.put('pages', page('a.md', { title: 'local conflict' }, { updatedAt: 500 }));
  const res = await engine.syncNow();
  // Push uses the live record (title 'local conflict', updatedAt 500) which ties the server.
  assert.equal(res.ok, true);
  assert.equal(res.conflicts, 1);
  assert.equal((await storage.get('pages', 'a.md')).title, 'server');
  assert.deepEqual((await storage.getMeta()).dirty.pages, {});
});

test('pull loop follows hasMore with the since cursor and applies every page', async () => {
  const server = new FakeServer();
  for (let i = 1; i <= 5; i++) server.seed('notes', note(`n${i}`, { updatedAt: 100 + i }));
  const storage = new MemoryStorage();
  const { engine } = makeEngine({ server, storage, pullLimit: 2 });
  await signIn(server, storage);

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pulled, 5);
  assert.equal(res.pushed, 0);
  const pullCalls = server.calls.filter((c) => c.path === '/api/v1/sync/pull');
  assert.equal(pullCalls.length, 3);
  assert.deepEqual(pullCalls.map((c) => c.query.get('since')), ['0', '2', '4']);
  assert.deepEqual(pullCalls.map((c) => c.query.get('limit')), ['2', '2', '2']);

  const all = await storage.getAll('notes');
  assert.deepEqual(all.map((n) => n.id).sort(), ['n1', 'n2', 'n3', 'n4', 'n5']);
  const meta = await storage.getMeta();
  assert.equal(meta.cursor, 5);
  assert.equal(meta.lastSyncAt, clock);
  assert.deepEqual(meta.dirty.notes, {}, 'remote-applied records are never dirty');
  assert.deepEqual(meta.dirty, { notes: {}, pages: {}, sources: {}, topics: {} });
});

test('pull loop stops in one page when hasMore is false', async () => {
  const server = new FakeServer();
  server.seed('notes', note('n1'));
  const storage = new MemoryStorage();
  const { engine } = makeEngine({ server, storage });
  await signIn(server, storage);
  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pulled, 1);
  assert.equal(server.calls.filter((c) => c.path === '/api/v1/sync/pull').length, 1);
  assert.equal((await storage.getMeta()).cursor, 1);
});

test('pull merges pages, sources and topics and applies tombstones for all kinds', async () => {
  const server = new FakeServer();
  server.seed('notes', note('n1', { updatedAt: 100 }));
  server.seed('pages', page('p1.md', { updatedAt: 101 }));
  server.seed('sources', source('s1', { updatedAt: 102 }));
  server.seed('topics', topic('t1', { updatedAt: 103 }));
  server.seed('notes', { id: 'n1', updatedAt: 200, deleted: true }); // remote delete wins over the earlier copy
  server.seed('pages', { path: 'p1.md', updatedAt: 201, deleted: true });
  server.seed('sources', { id: 's1', updatedAt: 202, deleted: true });
  server.seed('topics', { id: 't1', updatedAt: 203, deleted: true });
  const storage = new MemoryStorage();
  const { engine } = makeEngine({ server, storage, pullLimit: 3 });
  await signIn(server, storage);

  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  // the server replaces a record in place when it is seeded again, so the
  // pull carries the 4 latest rows (the tombstones), spread over 2 pages.
  assert.equal(res.pulled, 4);
  for (const kind of ['notes', 'pages', 'sources', 'topics']) {
    assert.deepEqual(await storage.getAll(kind), [], `${kind} should be deleted by the tombstones`);
  }
  assert.equal((await storage.getMeta()).cursor, 8);
  assert.deepEqual((await storage.getMeta()).dirty, { notes: {}, pages: {}, sources: {}, topics: {} });
});

test('cursor persists across engine instances: a new engine only pulls what it has not seen', async () => {
  const server = new FakeServer();
  server.seed('notes', note('n1', { updatedAt: 100 }));
  server.seed('notes', note('n2', { updatedAt: 101 }));
  server.seed('notes', note('n3', { updatedAt: 102 }));
  const storage = new MemoryStorage();
  await signIn(server, storage);

  const first = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock, pullLimit: 2 });
  const r1 = await first.syncNow();
  assert.equal(r1.ok, true);
  assert.equal(r1.pulled, 3);
  assert.equal((await storage.getMeta()).cursor, 3);

  server.seed('notes', note('n4', { updatedAt: 103 }));
  const second = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock + 5, pullLimit: 2 });
  const state = await second.init();
  assert.equal(state.status, 'idle');
  assert.equal(state.username, 'alice');
  assert.equal(state.lastSyncAt, clock);

  server.calls.length = 0;
  const r2 = await second.syncNow();
  assert.equal(r2.ok, true);
  assert.equal(r2.pulled, 1);
  assert.equal(r2.pushed, 0);
  assert.equal(server.calls[0].path, '/api/v1/sync/pull');
  assert.equal(server.calls[0].query.get('since'), '3', 'starts from the persisted cursor');
  assert.equal((await storage.getMeta()).cursor, 4);
  assert.deepEqual((await storage.getAll('notes')).map((n) => n.id).sort(), ['n1', 'n2', 'n3', 'n4']);
});

test('a synchronised client with no new changes makes no push and keeps the cursor', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });
  await engine.syncNow();
  server.calls.length = 0;
  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 0);
  assert.equal(res.pulled, 0);
  assert.equal(server.calls.filter((c) => c.path === '/api/v1/sync/push').length, 0);
  assert.equal(server.calls.filter((c) => c.path === '/api/v1/sync/pull').length, 1);
  assert.equal(server.calls[0].query.get('since'), '1');
  assert.equal((await storage.getMeta()).cursor, 1);
});

test('401 during push keeps local data and dirty flags, marks authRequired, and a re-login pushes them', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1', { title: 'first' }), { updatedAt: 100 });
  const okRes = await engine.syncNow();
  assert.equal(okRes.ok, true);
  assert.equal(server.get('notes', 'n1').title, 'first');

  // Session expires on the server.
  server.revokeAllTokens();
  await engine.saveLocal('notes', note('n1', { title: 'edited while logged out' }), { updatedAt: 200 });

  const res = await engine.syncNow();
  assert.equal(res.ok, false);
  assert.equal(res.authRequired, true);
  assert.equal(res.error.status, 401);
  assert.match(res.message, /登录/);
  assert.equal(res.pushed, 0);
  assert.equal(engine.getState().status, 'authRequired');
  assert.equal(engine.getState().authRequired, true);

  const meta = await storage.getMeta();
  assert.equal(meta.needsLogin, true);
  assert.equal(typeof meta.token, 'string');
  assert.ok(meta.token.length > 0);
  assert.equal(meta.needsLogin, true);
  assert.deepEqual(meta.dirty.notes.n1, { deleted: false, updatedAt: 200 });
  assert.equal((await storage.get('notes', 'n1')).title, 'edited while logged out');
  assert.equal(server.get('notes', 'n1').title, 'first', 'nothing reached the server');

  // Re-login: existing local (dirty) data is pushed again immediately.
  const relog = await engine.login({ serverUrl: '', username: 'alice', password: 'password123' });
  assert.equal(relog.ok, true);
  assert.equal(server.get('notes', 'n1').title, 'edited while logged out');
  assert.equal((await storage.get('notes', 'n1')).title, 'edited while logged out');
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
  assert.equal((await storage.getMeta()).needsLogin, false);
  assert.equal(engine.getState().status, 'synced');
});

test('401 during pull: push result kept, local data intact, cursor not advanced, auth surfaced', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1', { title: 'v1' }), { updatedAt: 100 });
  await engine.syncNow();
  const cursorBefore = (await storage.getMeta()).cursor;
  assert.ok(cursorBefore > 0);

  let failPull = true;
  const flakyFetch = async (url, init) => {
    if (failPull && String(url).includes('/sync/pull')) {
      return { ok: false, status: 401, async text() { return JSON.stringify({ error: { code: 'unauthorized', message: 'Token revoked' } }); } };
    }
    return server.fetch(url, init);
  };
  const engine2 = new SyncEngine({ storage, fetchImpl: flakyFetch, now: () => clock });
  await engine2.saveLocal('notes', note('n1', { title: 'v2' }), { updatedAt: 200 });

  const res = await engine2.syncNow();
  assert.equal(res.ok, false);
  assert.equal(res.authRequired, true);
  assert.equal(res.error.status, 401);
  assert.equal(res.pushed, 1, 'push had succeeded before pull hit 401');
  const meta = await storage.getMeta();
  assert.equal(meta.needsLogin, true);
  assert.equal(meta.cursor, cursorBefore, 'cursor must not advance on an auth error');
  assert.equal((await storage.get('notes', 'n1')).title, 'v2', 'local record kept');
  assert.equal(server.get('notes', 'n1').title, 'v2');
  assert.equal(engine2.getState().status, 'authRequired');

  // Re-login restores the session; the pulled state is consistent.
  failPull = false;
  const relog = await engine2.login({ serverUrl: '', username: 'alice', password: 'password123' });
  assert.equal(relog.ok, true);
  assert.equal(relog.authRequired, undefined);
  assert.equal((await storage.get('notes', 'n1')).title, 'v2');
  assert.equal((await storage.getMeta()).needsLogin, false);
});

test('init() reports authRequired when a previous sync hit 401', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });
  server.revokeAllTokens();
  const res = await engine.syncNow();
  assert.equal(res.authRequired, true);
  const fresh = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock });
  const state = await fresh.init();
  assert.equal(state.status, 'authRequired');
  assert.equal(state.authRequired, true);
  assert.match(state.message, /重新登录/);
});

test('fresh login marks every existing local record dirty (keeping tombstones) and syncs them', async () => {
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  const storage = new MemoryStorage();
  const engine = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock });

  // Local data created before anyone signed in (e.g. offline usage).
  await storage.put('notes', note('n1', { updatedAt: 100 }));
  await storage.put('notes', note('n2', { updatedAt: 200 }));
  await storage.put('pages', page('concepts/a.md', { updatedAt: 300 }));
  await storage.put('sources', source('s1', { updatedAt: 400 }));
  await storage.put('topics', topic('t1', { createdAt: 50, lastUsedAt: 450, updatedAt: 450 }));
  const preMeta = await storage.getMeta();
  preMeta.dirty.notes.gone = { deleted: true, updatedAt: 350 };
  await storage.setMeta(preMeta);
  assert.deepEqual(Object.keys((await storage.getMeta()).dirty.notes).sort(), ['gone'], 'only the tombstone is dirty before login');

  const res = await engine.login({ serverUrl: '', username: 'alice', password: 'password123' });
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 6, 'all five live local records plus the tombstone were pushed');
  assert.equal(server.get('notes', 'n1').updatedAt, 100);
  assert.equal(server.get('notes', 'n2').updatedAt, 200);
  assert.equal(server.get('pages', 'concepts/a.md').updatedAt, 300);
  assert.equal(server.get('sources', 's1').updatedAt, 400);
  assert.equal(server.get('topics', 't1').updatedAt, 450);
  assert.equal(server.get('notes', 'gone').deleted, true, 'the pre-existing tombstone is kept and pushed');
  assert.equal(server.get('notes', 'gone').updatedAt, 350);
  // local data still intact (including records uploaded)
  assert.equal((await storage.get('notes', 'n1')).title, 'Note n1');
  assert.equal((await storage.get('pages', 'concepts/a.md')).path, 'concepts/a.md');
  const meta = await storage.getMeta();
  assert.equal(meta.token.length > 0, true);
  assert.equal(meta.username, 'alice');
  assert.equal(meta.needsLogin, false);
  assert.equal(meta.cursor, 6);
  assert.deepEqual(meta.dirty, { notes: {}, pages: {}, sources: {}, topics: {} });
  assert.equal(engine.getState().status, 'synced');
  assert.equal(engine.getState().username, 'alice');
});

test('fresh login keeps local newer edits when the server has an older copy of the same record', async () => {
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  server.seed('notes', note('n1', { title: 'server old' }, { updatedAt: 100 }));
  const storage = new MemoryStorage();
  const engine = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock });
  await storage.put('notes', note('n1', { title: 'local newer' }, { updatedAt: 500 }));
  await engine.login({ serverUrl: '', username: 'alice', password: 'password123' });
  assert.equal(server.get('notes', 'n1').title, 'local newer');
  assert.equal((await storage.get('notes', 'n1')).title, 'local newer');
  assert.equal((await storage.getMeta()).dirty.notes.n1, undefined);
});

test('login failure (401) leaves local data and dirty map untouched and stores no token', async () => {
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  const storage = new MemoryStorage();
  const engine = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock });
  await storage.put('notes', note('n1', { updatedAt: 100 }));

  const res = await engine.login({ serverUrl: '', username: 'alice', password: 'wrongpass9' });
  assert.equal(res.ok, false);
  assert.equal(res.message, '用户名或密码错误');
  assert.deepEqual(await storage.get('notes', 'n1'), note('n1', { updatedAt: 100 }));
  const meta = await storage.getMeta();
  assert.equal(meta.token, null);
  assert.equal(meta.cursor, 0);
  assert.deepEqual(meta.dirty, { notes: {}, pages: {}, sources: {}, topics: {} });
  assert.equal(server.pushCalls, 0);
  assert.equal(engine.getState().status, 'signedOut');
});

test('login validates credentials and server URL locally before any network call', async () => {
  const { server, engine } = makeEngine();
  const badName = await engine.login({ serverUrl: '', username: 'ab', password: 'password123' });
  assert.equal(badName.ok, false);
  assert.match(badName.message, /用户名/);
  const badPass = await engine.login({ serverUrl: '', username: 'alice', password: 'short' });
  assert.equal(badPass.ok, false);
  assert.match(badPass.message, /密码/);
  const badUrl = await engine.login({ serverUrl: 'ftp://host', username: 'alice', password: 'password123' });
  assert.equal(badUrl.ok, false);
  assert.match(badUrl.message, /http/);
  assert.equal(server.calls.length, 0);
});

test('network error on login is reported and stores no token', async () => {
  const storage = new MemoryStorage();
  const engine = new SyncEngine({
    storage,
    fetchImpl: async () => { throw new TypeError('Failed to fetch'); },
    now: () => clock,
  });
  await storage.put('notes', note('n1', { updatedAt: 100 }));
  const res = await engine.login({ serverUrl: 'http://192.168.1.5:8787', username: 'alice', password: 'password123' });
  assert.equal(res.ok, false);
  assert.equal(res.error.status, 0);
  assert.match(res.message, /无法连接服务器/);
  const meta = await storage.getMeta();
  assert.equal(meta.token, null);
  assert.deepEqual(meta.dirty.notes, {});
  assert.equal(await storage.get('notes', 'n1') !== null, true);
});

test('register creates an account and syncs pre-existing local data', async () => {
  const server = new FakeServer();
  const storage = new MemoryStorage();
  const engine = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock });
  await storage.put('notes', note('n1', { updatedAt: 100 }));
  const res = await engine.register({ serverUrl: '', username: 'newuser', password: 'password123' });
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 1);
  assert.equal(server.get('notes', 'n1', 'newuser').title, 'Note n1');
  assert.equal((await storage.getMeta()).username, 'newuser');
  assert.equal(engine.getState().status, 'synced');
});

test('register maps 409 username_taken to a clear message', async () => {
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  const storage = new MemoryStorage();
  const engine = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock });
  const res = await engine.register({ serverUrl: '', username: 'alice', password: 'password123' });
  assert.equal(res.ok, false);
  assert.equal(res.error.status, 409);
  assert.equal(res.message, '用户名已被占用，请换一个');
  assert.equal((await storage.getMeta()).token, null);
});

test('concurrent syncNow calls are serialized by the mutex (one sync at a time)', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });

  let release;
  const gate = new Promise((resolve) => { release = resolve; });
  let enteredResolve;
  const entered = new Promise((resolve) => { enteredResolve = resolve; });
  server.beforeHandle = async (method, path) => {
    if (method === 'POST' && path === '/api/v1/sync/push') {
      enteredResolve();
      await gate;
    }
  };

  const p1 = engine.syncNow();
  await entered;
  const p2 = engine.syncNow();
  const p3 = engine.syncNow();
  await sleep(30);
  // While push #1 is in flight, the later calls must not have touched the server.
  assert.equal(server.maxActive, 1);
  assert.equal(server.pushCalls, 0);
  assert.equal(server.calls.length, 0);
  release();
  const [r1, r2, r3] = await Promise.all([p1, p2, p3]);
  assert.equal(r1.ok, true);
  assert.equal(r2.ok, true);
  assert.equal(r3.ok, true);
  assert.equal(r1.pushed, 1);
  assert.equal(r2.pushed, 0);
  assert.equal(r3.pushed, 0);
  assert.equal(server.pushCalls, 1, 'only the first run pushes the dirty record');
  assert.equal(server.maxActive, 1, 'never two requests from the same engine at once');
  assert.equal((await storage.getMeta()).cursor, 1);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
});

test('an edit made while a push is in flight is not overwritten and is pushed by a follow-up batch', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1', { title: 'first' }), { updatedAt: 100 });

  let release;
  const gate = new Promise((resolve) => { release = resolve; });
  let enteredResolve;
  const entered = new Promise((resolve) => { enteredResolve = resolve; });
  server.beforeHandle = async (method, path) => {
    if (method === 'POST' && path === '/api/v1/sync/push') {
      enteredResolve();
      await gate;
    }
  };

  const p1 = engine.syncNow();
  await entered;
  // Local edit lands after the push request was sent but before its response.
  await engine.saveLocal('notes', note('n1', { title: 'second' }), { updatedAt: 200 });
  release();
  const r1 = await p1;
  assert.equal(r1.ok, true);
  server.beforeHandle = null;

  const local = await storage.get('notes', 'n1');
  assert.equal(local.title, 'second', 'newer local edit must not be overwritten by the older in-flight push');
  // The stale in-flight push was accepted first (ts 100), then the push loop
  // re-read the still-dirty entry and sent the newer edit (ts 200) in a second
  // batch within the same sync.
  assert.equal(r1.pushed, 2, 'stale push + follow-up push of the newer edit');
  assert.equal(server.get('notes', 'n1').title, 'second');
  assert.equal(server.get('notes', 'n1').updatedAt, 200);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});

  const r2 = await engine.syncNow();
  assert.equal(r2.ok, true);
  assert.equal(r2.pushed, 0);
  assert.equal(server.get('notes', 'n1').title, 'second');
  assert.equal(server.get('notes', 'n1').updatedAt, 200);
});

test('push batches respect pushLimit and clear all dirty records', async () => {
  const server = new FakeServer();
  const storage = new MemoryStorage();
  const engine = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock, pushLimit: 2 });
  await signIn(server, storage);
  for (let i = 1; i <= 5; i++) await engine.saveLocal('notes', note(`n${i}`), { updatedAt: 100 + i });
  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(res.pushed, 5);
  assert.equal(server.pushCalls, 3);
  assert.deepEqual(server.calls.filter((c) => c.path === '/api/v1/sync/push').map((c) => c.body.changes.notes.length), [2, 2, 1]);
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
  assert.equal((await storage.getAll('notes')).length, 5);
});

test('pull protects a local edit newer than the remote copy and keeps it dirty', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  // Remote copy at updatedAt 100 exists; local dirty edit at 500 not yet pushed.
  server.seed('notes', note('n1', { title: 'remote old' }, { updatedAt: 100 }));
  await engine.saveLocal('notes', note('n1', { title: 'local new' }), { updatedAt: 500 });
  // Make the server ignore the push (simulate a lagging/partial response) by failing the push?
  // Instead simulate by checking _applyPullPage directly through a custom fetch that 500s on push.
  let failPush = true;
  const wrapped = async (url, init) => {
    if (failPush && String(url).includes('/sync/push')) {
      return { ok: false, status: 500, async text() { return JSON.stringify({ error: { code: 'internal', message: 'boom' } }); } };
    }
    return server.fetch(url, init);
  };
  const e2 = new SyncEngine({ storage, fetchImpl: wrapped, now: () => clock });
  const failed = await e2.syncNow();
  assert.equal(failed.ok, false);
  assert.equal(failed.message, '服务器内部错误，请稍后重试');
  assert.equal((await storage.get('notes', 'n1')).title, 'local new');
  assert.deepEqual((await storage.getMeta()).dirty.notes.n1, { deleted: false, updatedAt: 500 });

  failPush = false;
  const ok = await e2.syncNow();
  assert.equal(ok.ok, true);
  assert.equal(server.get('notes', 'n1').title, 'local new');
  assert.equal((await storage.get('notes', 'n1')).title, 'local new');
});

test('a remote copy newer than a dirty local record replaces it and clears dirty during pull', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1', { title: 'local dirty' }), { updatedAt: 100 });
  // Cannot easily skip push, so set the dirty entry to a record the server will conflict... simpler:
  // directly exercise pull via a server that has a newer copy and an empty dirty push result:
  // Use a dirty record the server does not know about with an older timestamp than a seeded server copy?
  // Push would resolve it. Instead exercise _applyPullPage with a fresh page response.
  const meta = await storage.getMeta();
  meta.dirty.notes.n1 = { deleted: false, updatedAt: 100 };
  meta.cursor = 0;
  await storage.setMeta(meta);
  // Directly call the pull-apply helper as the engine's pull path does.
  const applied = await engine._applyPullPage({
    cursor: 5,
    hasMore: false,
    notes: [note('n1', { title: 'remote newer' }, { updatedAt: 300 })],
    pages: [], sources: [], topics: [],
  });
  assert.equal(applied, 1);
  assert.equal((await storage.get('notes', 'n1')).title, 'remote newer');
  assert.equal((await storage.getMeta()).dirty.notes.n1, undefined);

  // Older remote copy must be ignored while a newer dirty edit exists.
  await engine.saveLocal('notes', note('n1', { title: 'local newer' }), { updatedAt: 400 });
  const applied2 = await engine._applyPullPage({
    cursor: 6, hasMore: false,
    notes: [note('n1', { title: 'remote older' }, { updatedAt: 350 })],
    pages: [], sources: [], topics: [],
  });
  assert.equal(applied2, 0);
  assert.equal((await storage.get('notes', 'n1')).title, 'local newer');
  assert.deepEqual((await storage.getMeta()).dirty.notes.n1, { deleted: false, updatedAt: 400 });
});

test('a pull loop that never advances the cursor stops with a clear error', async () => {
  const server = new FakeServer();
  await server.addUser('alice', 'password123');
  const token = server.issueToken('alice');
  const storage = new MemoryStorage({ ...defaultMeta(), token, username: 'alice' });
  const fetchImpl = async (url) => {
    if (String(url).includes('/sync/pull')) {
      return { ok: true, status: 200, async text() { return JSON.stringify({ cursor: 0, hasMore: true, notes: [], pages: [], sources: [], topics: [] }); } };
    }
    return { ok: true, status: 200, async text() { return JSON.stringify({ cursor: 0, applied: 0, conflicts: {} }); } };
  };
  const engine = new SyncEngine({ storage, fetchImpl, now: () => clock });
  const res = await engine.syncNow();
  assert.equal(res.ok, false);
  assert.match(res.message, /游标没有前进/);
  assert.equal(engine.getState().status, 'error');
});

test('pull loop is bounded by maxPullPages and persists the advanced cursor', async () => {
  const server = new FakeServer();
  await server.addUser('alice', 'password123');
  const token = server.issueToken('alice');
  const storage = new MemoryStorage({ ...defaultMeta(), token, username: 'alice' });
  let calls = 0;
  const fetchImpl = async (url) => {
    if (String(url).includes('/sync/pull')) {
      calls++;
      const since = Number(new URL(String(url), 'http://x').searchParams.get('since'));
      return { ok: true, status: 200, async text() { return JSON.stringify({ cursor: since + 1, hasMore: true, notes: [], pages: [], sources: [], topics: [] }); } };
    }
    return { ok: true, status: 200, async text() { return JSON.stringify({ cursor: 0, applied: 0, conflicts: {} }); } };
  };
  const engine = new SyncEngine({ storage, fetchImpl, now: () => clock, maxPullPages: 3 });
  const res = await engine.syncNow();
  assert.equal(res.ok, false);
  assert.match(res.message, /分页次数过多/);
  assert.equal(calls, 3);
  assert.equal((await storage.getMeta()).cursor, 3, 'cursor from completed pages is kept');
});

test('logout calls the server, clears token/cursor/dirty and keeps local records', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });
  await engine.syncNow();
  assert.equal(await storage.get('notes', 'n1') !== null, true);
  const metaBefore = await storage.getMeta();
  assert.ok(metaBefore.token);

  const res = await engine.logout();
  assert.equal(res.ok, true);
  assert.equal(res.message, '已退出登录');
  assert.equal(engine.getState().status, 'signedOut');
  assert.equal(engine.getState().username, null);
  const meta = await storage.getMeta();
  assert.equal(meta.token, null);
  assert.equal(meta.username, null);
  assert.equal(meta.cursor, 0);
  assert.deepEqual(meta.dirty, { notes: {}, pages: {}, sources: {}, topics: {} });
  assert.equal((await storage.get('notes', 'n1')).title, 'Note n1', 'local cache is kept after logout');
  // server-side token is revoked
  assert.equal(server.tokens.has(metaBefore.token), false);
  // and a sync after logout is a no-op
  const after = await engine.syncNow();
  assert.equal(after.ok, false);
  assert.equal(after.message, '未登录');
});

test('logout still clears local session when the server is unreachable', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  server.fail = (method, path) => (method === 'POST' && path === '/api/v1/auth/logout' ? { status: 500, body: { error: { code: 'internal', message: 'down' } } } : null);
  const res = await engine.logout();
  assert.equal(res.ok, true);
  assert.equal((await storage.getMeta()).token, null);
  assert.equal(engine.getState().status, 'signedOut');
});

test('switching account or server keeps separate local namespaces (shared localStorage)', async () => {
  const { LocalStorageStorage } = await import('../src/storage.js');
  const map = new Map();
  const ls = { getItem: (k) => (map.has(k) ? map.get(k) : null), setItem: (k, v) => map.set(k, String(v)), removeItem: (k) => map.delete(k) };
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  server.addUser('bob', 'password123');

  const aliceStore = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('http://a', 'alice') });
  const alice = new SyncEngine({ storage: aliceStore, fetchImpl: server.fetch, now: () => clock });
  await alice.saveLocal('notes', note('alice-note'), { updatedAt: 100 });
  const r1 = await alice.login({ serverUrl: 'http://a', username: 'alice', password: 'password123' });
  assert.equal(r1.ok, true);

  const bobStore = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('http://a', 'bob') });
  const bob = new SyncEngine({ storage: bobStore, fetchImpl: server.fetch, now: () => clock });
  await bob.saveLocal('notes', note('bob-note'), { updatedAt: 200 });
  const r2 = await bob.login({ serverUrl: 'http://a', username: 'bob', password: 'password123' });
  assert.equal(r2.ok, true);

  assert.equal((await aliceStore.getAll('notes')).length, 1);
  assert.equal((await bobStore.getAll('notes')).length, 1);
  assert.equal((await aliceStore.get('notes', 'bob-note')), null);
  assert.equal((await bobStore.get('notes', 'alice-note')), null);
  // Same username on a different server gets its own namespace too.
  assert.notEqual(namespaceFor('http://a', 'alice'), namespaceFor('http://b', 'alice'));
  const aliceOther = new LocalStorageStorage({ localStorage: ls, namespace: namespaceFor('http://b', 'alice') });
  assert.equal((await aliceOther.getAll('notes')).length, 0);
});

test('saveLocal validates records and bumps updatedAt monotonically', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await assert.rejects(() => engine.saveLocal('notes', note('n1', { title: 'a'.repeat(4097) })), /4096/);
  assert.equal(await storage.get('notes', 'n1'), null, 'invalid record is not stored');
  await assert.rejects(() => engine.saveLocal('pages', page('/bad.md')), /不能以 \/ 开头/);
  await assert.rejects(() => engine.saveLocal('pages', page('a/../b.md')), /\.\./);

  const a = await engine.saveLocal('notes', note('n1'), { updatedAt: 500 });
  assert.equal(a.updatedAt, 500);
  const b = await engine.saveLocal('notes', note('n1', { title: 'again' }), { updatedAt: 500 });
  assert.equal(b.updatedAt, 501, 'same-ms edit bumps updatedAt so ordering is strict');
  const c = await engine.saveLocal('notes', note('n1', { title: 'third' }), { updatedAt: 100 });
  assert.equal(c.updatedAt, 502, 'clock going backwards never lowers updatedAt');
  // delete then recreate also moves forward
  const d = await engine.deleteLocal('notes', 'n1', { updatedAt: 100 });
  assert.equal(d.updatedAt, 503);
  const e = await engine.saveLocal('notes', note('n1', { title: 'reborn' }), { updatedAt: 100 });
  assert.equal(e.updatedAt, 504);
  assert.deepEqual((await storage.getMeta()).dirty.notes.n1, { deleted: false, updatedAt: 504 });
});

test('topic updatedAt derives from lastUsedAt/createdAt on push', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  await engine.saveLocal('topics', topic('tp1', { createdAt: 5000, lastUsedAt: 9000, updatedAt: 1 }), { updatedAt: 100 });
  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.equal(server.lastPushBody.changes.topics[0].updatedAt, 9000);
  assert.equal(server.get('topics', 'tp1').updatedAt, 9000);
  assert.deepEqual((await storage.getMeta()).dirty.topics, {});
});

test('pushing a dirty live record whose local copy vanished sends a tombstone', async () => {
  const { server, storage, engine } = makeEngine();
  await signIn(server, storage);
  const meta = await storage.getMeta();
  meta.dirty.notes.ghost = { deleted: false, updatedAt: 777 };
  await storage.setMeta(meta);
  const res = await engine.syncNow();
  assert.equal(res.ok, true);
  assert.deepEqual(server.lastPushBody.changes.notes[0], { id: 'ghost', updatedAt: 777, deleted: true });
  assert.deepEqual((await storage.getMeta()).dirty.notes, {});
});

test('ApiClient injected through apiFactory receives the meta serverUrl', async () => {
  const server = new FakeServer();
  const storage = new MemoryStorage();
  const seenUrls = [];
  const engine = new SyncEngine({
    storage,
    fetchImpl: server.fetch,
    now: () => clock,
    apiFactory: (serverUrl) => {
      seenUrls.push(serverUrl);
      return new ApiClient({ serverUrl, fetchImpl: server.fetch });
    },
  });
  server.addUser('alice', 'password123');
  await engine.login({ serverUrl: 'http://localhost:8787', username: 'alice', password: 'password123' });
  assert.ok(seenUrls.includes('http://localhost:8787'));
  // Cross-origin absolute requests still hit the fake server.
  assert.equal((await storage.getMeta()).serverUrl, 'http://localhost:8787');
  assert.equal(engine.getState().status, 'synced');
});

test('onChange is notified of sync state transitions', async () => {
  const server = new FakeServer();
  const storage = new MemoryStorage();
  const statuses = [];
  const engine = new SyncEngine({
    storage, fetchImpl: server.fetch, now: () => clock,
    onChange: (s) => statuses.push(s.status),
  });
  await signIn(server, storage);
  await engine.saveLocal('notes', note('n1'), { updatedAt: 100 });
  await engine.syncNow();
  assert.deepEqual(statuses, ['syncing', 'synced']);
  // a throwing listener never breaks sync
  const engine2 = new SyncEngine({ storage, fetchImpl: server.fetch, now: () => clock, onChange: () => { throw new Error('ui bug'); } });
  const res = await engine2.syncNow();
  assert.equal(res.ok, true);

  // large payload is pushed with UTF-8 JSON and parsed back intact on the server
  await engine2.saveLocal('notes', note('big', { content: '中文内容 🚀 '.repeat(2000) }), { updatedAt: 500 });
  const big = await engine2.syncNow();
  assert.equal(big.ok, true);
  assert.equal(server.get('notes', 'big').content, '中文内容 🚀 '.repeat(2000));
  assert.ok(enc.encode(JSON.stringify(server.lastPushBody)).length > 1000);
});
