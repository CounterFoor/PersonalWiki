import test from 'node:test';
import assert from 'node:assert/strict';
import {
  ApiError, normalizeServerUrl, canonicalServerUrl, ApiClient,
  validateCredentials, authErrorMessage, syncErrorMessage,
} from '../src/api.js';
import { FakeServer } from './helpers.mjs';

test('normalizeServerUrl: empty stays empty (same origin)', () => {
  assert.equal(normalizeServerUrl(''), '');
  assert.equal(normalizeServerUrl('   '), '');
  assert.equal(normalizeServerUrl(null), '');
  assert.equal(normalizeServerUrl(undefined), '');
});

test('normalizeServerUrl strips trailing slashes and adds http:// when no scheme', () => {
  assert.equal(normalizeServerUrl('http://192.168.1.5:8787/'), 'http://192.168.1.5:8787');
  assert.equal(normalizeServerUrl('http://192.168.1.5:8787///'), 'http://192.168.1.5:8787');
  assert.equal(normalizeServerUrl('  https://sync.example.com/  '), 'https://sync.example.com');
  assert.equal(normalizeServerUrl('localhost:8787'), 'http://localhost:8787');
  assert.equal(normalizeServerUrl('192.168.1.5:8787'), 'http://192.168.1.5:8787');
  assert.equal(normalizeServerUrl('http://host:8787/base/'), 'http://host:8787/base');
});

test('normalizeServerUrl rejects non-http protocols and garbage with a readable error', () => {
  assert.throws(() => normalizeServerUrl('ftp://host'), /只支持 http/);
  assert.throws(() => normalizeServerUrl('file:///etc/passwd'), /只支持 http/);
  assert.throws(() => normalizeServerUrl('http://'), /服务器地址无效/);
  assert.throws(() => normalizeServerUrl('http://exa mple.com'), /服务器地址无效/);
});

test('canonicalServerUrl maps the page origin to "" and keeps other origins', () => {
  assert.equal(canonicalServerUrl('', 'http://localhost:8787'), '');
  assert.equal(canonicalServerUrl('http://localhost:8787', 'http://localhost:8787'), '');
  assert.equal(canonicalServerUrl('http://localhost:8787/', 'http://localhost:8787/'), '');
  assert.equal(canonicalServerUrl('http://other:9000', 'http://localhost:8787'), 'http://other:9000');
  assert.equal(canonicalServerUrl('localhost:8787', 'http://localhost:8787'), '');
});

test('ApiClient builds relative URLs by default and absolute URLs for custom servers', () => {
  const same = new ApiClient({ fetchImpl: () => {} });
  assert.equal(same.url('/health'), '/api/v1/health');
  assert.equal(same.url('/sync/pull?since=0&limit=500'), '/api/v1/sync/pull?since=0&limit=500');
  const custom = new ApiClient({ serverUrl: 'http://192.168.1.5:8787/', fetchImpl: () => {} });
  assert.equal(custom.url('/health'), 'http://192.168.1.5:8787/api/v1/health');
  assert.equal(custom.url('/sync/push'), 'http://192.168.1.5:8787/api/v1/sync/push');
});

test('ApiClient.health parses the health envelope', async () => {
  const server = new FakeServer();
  const api = new ApiClient({ fetchImpl: server.fetch });
  const res = await api.health();
  assert.deepEqual(res, { ok: true, service: 'plume-cloud', version: '1.0.0' });
  assert.equal(server.healthCalls, 1);
});

test('ApiClient.register sends JSON and returns token + user', async () => {
  const server = new FakeServer();
  const api = new ApiClient({ fetchImpl: server.fetch });
  const res = await api.register('alice', 'password123');
  assert.equal(typeof res.token, 'string');
  assert.equal(res.user.username, 'alice');
  const call = server.calls.at(-1);
  assert.equal(call.method, 'POST');
  assert.equal(call.path, '/api/v1/auth/register');
  assert.deepEqual(call.body, { username: 'alice', password: 'password123' });
});

test('ApiClient.login: 401 invalid_credentials surfaces ApiError and clear message', async () => {
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  const api = new ApiClient({ fetchImpl: server.fetch });
  await assert.rejects(() => api.login('alice', 'wrongpass1'), (err) => {
    assert.ok(err instanceof ApiError);
    assert.equal(err.status, 401);
    assert.equal(err.code, 'invalid_credentials');
    assert.equal(err.isAuth, true);
    assert.equal(err.isNetwork, false);
    assert.equal(authErrorMessage(err), '用户名或密码错误');
    return true;
  });
  const ok = await api.login('alice', 'password123');
  assert.equal(ok.user.username, 'alice');
});

test('ApiClient.register: 409 username_taken gives a clear message', async () => {
  const server = new FakeServer();
  server.addUser('alice', 'password123');
  const api = new ApiClient({ fetchImpl: server.fetch });
  await assert.rejects(() => api.register('alice', 'password123'), (err) => {
    assert.equal(err.status, 409);
    assert.equal(err.code, 'username_taken');
    assert.equal(authErrorMessage(err), '用户名已被占用，请换一个');
    return true;
  });
});

test('ApiClient login: 429 too_many_attempts gives a clear message', async () => {
  const server = new FakeServer();
  const api = new ApiClient({ fetchImpl: server.fetch });
  server.fail = (method, path) => (method === 'POST' && path === '/api/v1/auth/login'
    ? { status: 429, body: { error: { code: 'too_many_attempts', message: 'Too many attempts' } } }
    : null);
  await assert.rejects(() => api.login('alice', 'whatever1'), (err) => {
    assert.equal(err.status, 429);
    assert.equal(err.code, 'too_many_attempts');
    assert.equal(authErrorMessage(err), '尝试次数过多，请稍等一会儿再试');
    return true;
  });
});

test('ApiClient maps network failures to ApiError status 0 with a clear message', async () => {
  const api = new ApiClient({ fetchImpl: async () => { throw new TypeError('Failed to fetch'); } });
  await assert.rejects(() => api.health(), (err) => {
    assert.ok(err instanceof ApiError);
    assert.equal(err.status, 0);
    assert.equal(err.code, 'network_error');
    assert.equal(err.isNetwork, true);
    assert.equal(err.message, '无法连接服务器，请检查网络或服务器地址');
    assert.equal(authErrorMessage(err), '无法连接服务器，请检查服务器地址和网络后重试');
    assert.equal(syncErrorMessage(err), '网络不可用，稍后会自动重试');
    return true;
  });
});

test('ApiClient handles non-JSON responses and non-JSON error bodies', async () => {
  const html = { ok: true, status: 200, async text() { return '<html>not json</html>'; } };
  const api = new ApiClient({ fetchImpl: async () => html });
  await assert.rejects(() => api.health(), (err) => err.status === 200 && err.code === 'invalid_response');

  const bad = { ok: false, status: 502, async text() { return '<html>Bad Gateway</html>'; } };
  const api2 = new ApiClient({ fetchImpl: async () => bad });
  await assert.rejects(() => api2.health(), (err) => {
    assert.equal(err.status, 502);
    assert.equal(err.code, 'http_error');
    assert.equal(err.message, '服务器返回错误 (502)');
    return true;
  });
});

test('ApiClient attaches Bearer token on authenticated calls and encodes pull query', async () => {
  const server = new FakeServer();
  const { token } = { token: (() => { server.addUser('alice', 'password123'); return server.issueToken('alice'); })() };
  const api = new ApiClient({ fetchImpl: server.fetch });
  const me = await api.me(token);
  assert.equal(me.user.username, 'alice');
  const pull = await api.pull(token, 12, 5);
  assert.equal(pull.cursor, 12);
  const call = server.calls.at(-1);
  assert.equal(call.path, '/api/v1/sync/pull');
  assert.equal(call.query.get('since'), '12');
  assert.equal(call.query.get('limit'), '5');
  assert.equal(call.token, token);

  const pushed = await api.push(token, { notes: [], pages: [], sources: [], topics: [] });
  assert.equal(pushed.applied, 0);
  assert.equal(server.calls.at(-1).token, token);
  assert.equal(server.calls.at(-1).method, 'POST');

  const out = await api.logout(token);
  assert.deepEqual(out, { ok: true });
  await assert.rejects(() => api.me(token), (err) => err.status === 401);
});

test('ApiClient builds content-type header only when a body is present', async () => {
  const seen = [];
  const api = new ApiClient({ fetchImpl: async (url, init) => { seen.push({ url, init }); return { ok: true, status: 200, async text() { return '{}'; } }; } });
  await api.health();
  assert.equal(seen[0].url, '/api/v1/health');
  assert.equal('Content-Type' in seen[0].init.headers, false);
  assert.equal(seen[0].init.method, 'GET');
  await api.logout('tok');
  assert.equal(seen[1].init.headers['Content-Type'], 'application/json; charset=utf-8');
  assert.equal(seen[1].init.headers.Authorization, 'Bearer tok');
  assert.deepEqual(JSON.parse(seen[1].init.body), {});
});

test('validateCredentials mirrors the server rules', () => {
  assert.equal(validateCredentials('alice', 'password123'), null);
  assert.equal(validateCredentials('a_b.c-d', '12345678'), null);
  assert.equal(typeof validateCredentials('ab', 'password123'), 'string');
  assert.equal(typeof validateCredentials('a'.repeat(65), 'password123'), 'string');
  assert.equal(typeof validateCredentials('al ice', 'password123'), 'string');
  assert.equal(typeof validateCredentials('alice', 'short'), 'string');
  assert.equal(typeof validateCredentials('alice', 'a'.repeat(257)), 'string');
  assert.equal(validateCredentials('alice', 'short', { forRegister: false }), '密码长度需为 8–256 位');
  assert.equal(typeof validateCredentials('alice', '        ', { forRegister: true }), 'string');
});

test('authErrorMessage covers unknown errors and 400', () => {
  assert.equal(authErrorMessage(new ApiError(400, 'invalid_request', 'bad')), '输入不符合要求：用户名 3–64 位（字母、数字、_ . -），密码 8–256 位');
  assert.equal(authErrorMessage(null), '操作失败，请重试');
  assert.equal(authErrorMessage(new Error('boom')), 'boom');
  assert.equal(authErrorMessage(new ApiError(500, 'internal', '服务器炸了')), '服务器炸了');
  assert.equal(authErrorMessage(new ApiError(503, '', '')), '请求失败');
});

test('syncErrorMessage covers every documented sync error', () => {
  assert.equal(syncErrorMessage(null), '同步失败');
  assert.equal(syncErrorMessage(new ApiError(0, 'network_error', 'x')), '网络不可用，稍后会自动重试');
  assert.equal(syncErrorMessage(new ApiError(400, 'invalid_record', 'note.title exceeds 4096 bytes')), '本地记录未通过服务器校验：note.title exceeds 4096 bytes');
  assert.equal(syncErrorMessage(new ApiError(413, 'payload_too_large', 'x')), '本次同步内容过大，请稍后重试');
  assert.equal(syncErrorMessage(new ApiError(400, 'too_many_changes', 'x')), '本次同步内容过大，请稍后重试');
  assert.equal(syncErrorMessage(new ApiError(500, 'internal', 'x')), '服务器内部错误，请稍后重试');
  assert.equal(syncErrorMessage(new ApiError(409, 'conflict', '并发冲突')), '并发冲突');
  assert.equal(syncErrorMessage(new Error('weird')), 'weird');
});
