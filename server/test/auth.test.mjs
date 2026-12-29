import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { withServer, registerUser, TEST_PASSWORD } from '../test-support/helpers.mjs';

const API = '/api/v1';

function sha256Hex(text) {
  return crypto.createHash('sha256').update(text, 'utf8').digest('hex');
}

function assertUnauthorized(res) {
  assert.equal(res.status, 401);
  assert.equal(res.headers.get('content-type'), 'application/json; charset=utf-8');
  assert.equal(res.json?.error?.code, 'unauthorized');
  assert.equal(typeof res.json?.error?.message, 'string');
}

test('GET /api/v1/health returns service info without auth', async () => {
  await withServer(async (srv) => {
    const res = await srv.request('GET', `${API}/health`);
    assert.equal(res.status, 200);
    assert.deepEqual(res.json, { ok: true, service: 'plume-cloud', version: '1.0.0' });
    assert.equal(res.headers.get('content-type'), 'application/json; charset=utf-8');
    assert.equal(res.headers.get('access-control-allow-origin'), '*');
  });
});

test('register returns 201 with a 64-hex token and lowercase username', async () => {
  await withServer(async (srv) => {
    const before = Date.now();
    const res = await srv.request('POST', `${API}/auth/register`, {
      body: { username: 'Alice.Test', password: TEST_PASSWORD },
    });
    const after = Date.now();
    assert.equal(res.status, 201);
    assert.match(res.json.token, /^[0-9a-f]{64}$/);
    assert.equal(res.json.user.username, 'alice.test');
    assert.equal(typeof res.json.user.id, 'string');
    assert.ok(res.json.user.id.length > 0);
    assert.equal(typeof res.json.user.createdAt, 'number');
    assert.ok(res.json.user.createdAt >= before && res.json.user.createdAt <= after);
    assert.deepEqual(Object.keys(res.json.user).sort(), ['createdAt', 'id', 'username']);
  });
});

test('register accepts boundary-length usernames and passwords', async () => {
  await withServer(async (srv) => {
    const short = await srv.request('POST', `${API}/auth/register`, {
      body: { username: 'abc', password: '12345678' },
    });
    assert.equal(short.status, 201);
    assert.equal(short.json.user.username, 'abc');

    const longName = 'u'.repeat(64);
    const long = await srv.request('POST', `${API}/auth/register`, {
      body: { username: longName, password: 'p'.repeat(256) },
    });
    assert.equal(long.status, 201);
    assert.equal(long.json.user.username, longName);
  });
});

test('register rejects malformed usernames and passwords with 400 invalid_request', async () => {
  await withServer(async (srv) => {
    const badBodies = [
      { username: 'ab', password: TEST_PASSWORD }, // too short
      { username: 'a'.repeat(65), password: TEST_PASSWORD }, // too long
      { username: 'has space', password: TEST_PASSWORD },
      { username: 'bad@name', password: TEST_PASSWORD },
      { username: 'slash/name', password: TEST_PASSWORD },
      { username: '', password: TEST_PASSWORD },
      { username: 'validname', password: 'short' }, // < 8 chars
      { username: 'validname', password: 'x'.repeat(257) }, // > 256 chars
      { username: 'validname', password: '' },
      { username: 123, password: TEST_PASSWORD },
      { username: 'validname', password: 12345678 },
      { username: 'validname' },
      { password: TEST_PASSWORD },
      {},
    ];
    for (const body of badBodies) {
      const res = await srv.request('POST', `${API}/auth/register`, { body });
      assert.equal(res.status, 400, `expected 400 for ${JSON.stringify(body)}`);
      assert.equal(res.json.error.code, 'invalid_request');
      assert.equal(typeof res.json.error.message, 'string');
    }
    // None of the rejected attempts created a user.
    const row = srv.app.db.prepare('SELECT COUNT(*) AS c FROM users').get();
    assert.equal(row.c, 0);
  });
});

test('register rejects duplicate usernames case-insensitively with 409 username_taken', async () => {
  await withServer(async (srv) => {
    await registerUser(srv, 'Bob');
    const dup = await srv.request('POST', `${API}/auth/register`, {
      body: { username: 'BOB', password: 'another-password' },
    });
    assert.equal(dup.status, 409);
    assert.equal(dup.json.error.code, 'username_taken');
    const count = srv.app.db.prepare('SELECT COUNT(*) AS c FROM users').get();
    assert.equal(count.c, 1);
  });
});

test('passwords and tokens are stored only as hashes, with a 30-day session TTL', async () => {
  await withServer(async (srv) => {
    const reg = await registerUser(srv, 'carol', TEST_PASSWORD);
    const userRow = srv.app.db.prepare('SELECT * FROM users WHERE username = ?').get('carol');
    assert.match(userRow.password_hash, /^scrypt\$[0-9a-f]{32}\$[0-9a-f]{128}$/);
    assert.ok(!userRow.password_hash.includes(TEST_PASSWORD));

    // A second registration with the same password gets a different salt.
    const reg2 = await registerUser(srv, 'carol2', TEST_PASSWORD);
    const userRow2 = srv.app.db.prepare('SELECT * FROM users WHERE username = ?').get('carol2');
    assert.notEqual(
      userRow.password_hash.split('$')[1],
      userRow2.password_hash.split('$')[1],
    );

    const session = srv.app.db.prepare('SELECT * FROM sessions WHERE user_id = ?').get(reg.user.id);
    assert.equal(session.token_hash, sha256Hex(reg.token));
    assert.notEqual(session.token_hash, reg.token);
    assert.equal(session.expires_at - session.created_at, 30 * 24 * 60 * 60 * 1000);

    // The stored digest is what authenticates the raw token.
    const me = await srv.request('GET', `${API}/auth/me`, { token: reg.token });
    assert.equal(me.status, 200);
    assert.equal(me.json.user.id, reg.user.id);
    assert.notEqual(reg2.user.id, reg.user.id);
  });
});

test('login succeeds with correct credentials and is case-insensitive on username', async () => {
  await withServer(async (srv) => {
    const reg = await registerUser(srv, 'dave', TEST_PASSWORD);
    const res = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'DAVE', password: TEST_PASSWORD },
    });
    assert.equal(res.status, 200);
    assert.match(res.json.token, /^[0-9a-f]{64}$/);
    assert.notEqual(res.json.token, reg.token);
    assert.deepEqual(res.json.user, reg.user);
  });
});

test('login returns identical 401 invalid_credentials for wrong password and unknown user', async () => {
  await withServer(async (srv) => {
    await registerUser(srv, 'erin', TEST_PASSWORD);
    const wrongPassword = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'erin', password: 'wrong-password' },
    });
    const unknownUser = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'nobody-here', password: TEST_PASSWORD },
    });
    for (const res of [wrongPassword, unknownUser]) {
      assert.equal(res.status, 401);
      assert.deepEqual(res.json, {
        error: { code: 'invalid_credentials', message: 'Invalid username or password' },
      });
    }
    assert.deepEqual(wrongPassword.json, unknownUser.json);
    // No session was created.
    const sessions = srv.app.db.prepare('SELECT COUNT(*) AS c FROM sessions').get();
    assert.equal(sessions.c, 1); // only erin's registration session
  });
});

test('me requires a valid bearer token and returns the user', async () => {
  await withServer(async (srv) => {
    const reg = await registerUser(srv, 'frank');
    const ok = await srv.request('GET', `${API}/auth/me`, { token: reg.token });
    assert.equal(ok.status, 200);
    assert.deepEqual(ok.json, { user: reg.user });

    assertUnauthorized(await srv.request('GET', `${API}/auth/me`));
    assertUnauthorized(
      await srv.request('GET', `${API}/auth/me`, { token: '0'.repeat(64) }),
    );
    assertUnauthorized(await srv.request('GET', `${API}/auth/me`, { token: 'not-a-token' }));
    assertUnauthorized(
      await srv.request('GET', `${API}/auth/me`, { headers: { Authorization: 'Basic abc' } }),
    );
    assertUnauthorized(
      await srv.request('GET', `${API}/auth/me`, { headers: { Authorization: `Bearer ${reg.token} extra` } }),
    );
  });
});

test('logout revokes only the presented token', async () => {
  await withServer(async (srv) => {
    const reg = await registerUser(srv, 'grace');
    const login = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'grace', password: TEST_PASSWORD },
    });
    assert.equal(login.status, 200);
    const tokenA = reg.token;
    const tokenB = login.json.token;

    const out = await srv.request('POST', `${API}/auth/logout`, { token: tokenB });
    assert.equal(out.status, 200);
    assert.deepEqual(out.json, { ok: true });

    assertUnauthorized(await srv.request('GET', `${API}/auth/me`, { token: tokenB }));
    // The other session is untouched.
    const meA = await srv.request('GET', `${API}/auth/me`, { token: tokenA });
    assert.equal(meA.status, 200);
    assert.equal(meA.json.user.username, 'grace');
    // Logging out again with the revoked token is unauthorized.
    assertUnauthorized(await srv.request('POST', `${API}/auth/logout`, { token: tokenB }));
    // No token at all is unauthorized.
    assertUnauthorized(await srv.request('POST', `${API}/auth/logout`));
  });
});

test('login rate limiting: 10 failures then 429 too_many_attempts, even for the right password', async () => {
  await withServer(async (srv) => {
    await registerUser(srv, 'henry');
    for (let i = 0; i < 10; i += 1) {
      const res = await srv.request('POST', `${API}/auth/login`, {
        body: { username: 'henry', password: 'wrong-password' },
      });
      assert.equal(res.status, 401, `attempt ${i + 1} should be 401`);
      assert.equal(res.json.error.code, 'invalid_credentials');
    }
    const limited = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'henry', password: TEST_PASSWORD },
    });
    assert.equal(limited.status, 429);
    assert.equal(limited.json.error.code, 'too_many_attempts');
    assert.equal(typeof limited.json.error.message, 'string');

    // The limiter key includes the username, so another account is unaffected.
    await registerUser(srv, 'henry2');
    const other = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'henry2', password: TEST_PASSWORD },
    });
    assert.equal(other.status, 200);
  });
});

test('a successful login resets the failure counter', async () => {
  await withServer({ rateLimit: { maxFailures: 3, windowMs: 60_000 } }, async (srv) => {
    await registerUser(srv, 'iris');
    for (let i = 0; i < 2; i += 1) {
      const res = await srv.request('POST', `${API}/auth/login`, {
        body: { username: 'iris', password: 'wrong-password' },
      });
      assert.equal(res.status, 401);
    }
    const ok = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'iris', password: TEST_PASSWORD },
    });
    assert.equal(ok.status, 200);

    // Counter was cleared: two more failures are still just 401, not 429.
    for (let i = 0; i < 2; i += 1) {
      const res = await srv.request('POST', `${API}/auth/login`, {
        body: { username: 'iris', password: 'wrong-password' },
      });
      assert.equal(res.status, 401);
    }
    const ok2 = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'iris', password: TEST_PASSWORD },
    });
    assert.equal(ok2.status, 200);
  });
});

test('rate limit window slides and lets the user try again after it expires', async () => {
  await withServer({ rateLimit: { maxFailures: 2, windowMs: 150 } }, async (srv) => {
    await registerUser(srv, 'jack');
    for (let i = 0; i < 2; i += 1) {
      const res = await srv.request('POST', `${API}/auth/login`, {
        body: { username: 'jack', password: 'wrong-password' },
      });
      assert.equal(res.status, 401);
    }
    const blocked = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'jack', password: 'wrong-password' },
    });
    assert.equal(blocked.status, 429);

    await new Promise((resolve) => setTimeout(resolve, 220));
    const allowed = await srv.request('POST', `${API}/auth/login`, {
      body: { username: 'jack', password: TEST_PASSWORD },
    });
    assert.equal(allowed.status, 200);
  });
});

test('sessions expire after the configured TTL', async () => {
  await withServer({ tokenTtlMs: 80 }, async (srv) => {
    const reg = await registerUser(srv, 'kate');
    const session = srv.app.db.prepare('SELECT * FROM sessions WHERE user_id = ?').get(reg.user.id);
    assert.equal(session.expires_at - session.created_at, 80);
    const early = await srv.request('GET', `${API}/auth/me`, { token: reg.token });
    assert.equal(early.status, 200);

    await new Promise((resolve) => setTimeout(resolve, 140));
    assertUnauthorized(await srv.request('GET', `${API}/auth/me`, { token: reg.token }));
    // An expired token cannot log out either.
    assertUnauthorized(await srv.request('POST', `${API}/auth/logout`, { token: reg.token }));
  });
});

test('login rejects malformed credentials with 400 invalid_request', async () => {
  await withServer(async (srv) => {
    for (const body of [{}, { username: 'someone' }, { password: 'whatever-123' }, { username: 1, password: 'x'.repeat(10) }]) {
      const res = await srv.request('POST', `${API}/auth/login`, { body });
      assert.equal(res.status, 400);
      assert.equal(res.json.error.code, 'invalid_request');
    }
  });
});

test('malformed JSON bodies return 400 invalid_request', async () => {
  await withServer(async (srv) => {
    for (const rawBody of ['{not json', '', '   ', '{']) {
      const res = await srv.request('POST', `${API}/auth/register`, { rawBody });
      assert.equal(res.status, 400, `raw body ${JSON.stringify(rawBody)}`);
      assert.equal(res.json.error.code, 'invalid_request');
    }
    // Valid JSON that is not an object is also an invalid request.
    for (const rawBody of ['[]', '"text"', 'null', '42']) {
      const res = await srv.request('POST', `${API}/auth/register`, { rawBody });
      assert.equal(res.status, 400);
      assert.equal(res.json.error.code, 'invalid_request');
    }
    const reg = await registerUser(srv, 'leo');
    const pushBad = await srv.request('POST', `${API}/sync/push`, {
      token: reg.token,
      rawBody: '{broken',
    });
    assert.equal(pushBad.status, 400);
    assert.equal(pushBad.json.error.code, 'invalid_request');
  });
});

test('CORS headers are present and OPTIONS preflight returns 204', async () => {
  await withServer(async (srv) => {
    const preflight = await srv.request('OPTIONS', `${API}/sync/push`, {
      headers: {
        Origin: 'https://app.example',
        'Access-Control-Request-Method': 'POST',
        'Access-Control-Request-Headers': 'content-type, authorization',
      },
    });
    assert.equal(preflight.status, 204);
    assert.equal(preflight.headers.get('access-control-allow-origin'), '*');
    const allowHeaders = preflight.headers.get('access-control-allow-headers')?.toLowerCase() ?? '';
    assert.ok(allowHeaders.includes('content-type'));
    assert.ok(allowHeaders.includes('authorization'));
    const allowMethods = preflight.headers.get('access-control-allow-methods') ?? '';
    for (const m of ['GET', 'POST', 'OPTIONS']) {
      assert.ok(allowMethods.includes(m), `allow-methods should include ${m}`);
    }
    assert.equal(preflight.text, '');

    const get = await srv.request('GET', `${API}/health`, { headers: { Origin: 'https://app.example' } });
    assert.equal(get.headers.get('access-control-allow-origin'), '*');

    const err = await srv.request('GET', `${API}/auth/me`);
    assert.equal(err.status, 401);
    assert.equal(err.headers.get('access-control-allow-origin'), '*');
  });
});

test('unknown API routes return 404 JSON and wrong methods return 405 JSON', async () => {
  await withServer(async (srv) => {
    for (const path of [`${API}/unknown`, `${API}/auth/unknown`, `${API}/sync/push/`, '/api', '/api/', `${API}/`]) {
      const res = await srv.request('GET', path);
      assert.equal(res.status, 404, `expected 404 for GET ${path}`);
      assert.equal(res.headers.get('content-type'), 'application/json; charset=utf-8');
      assert.equal(res.json.error.code, 'not_found');
      assert.equal(res.headers.get('access-control-allow-origin'), '*');
    }

    const postHealth = await srv.request('POST', `${API}/health`, { body: {} });
    assert.equal(postHealth.status, 405);
    assert.equal(postHealth.json.error.code, 'method_not_allowed');
    assert.equal(postHealth.headers.get('allow'), 'GET');

    const getLogin = await srv.request('GET', `${API}/auth/login`);
    assert.equal(getLogin.status, 405);
    assert.equal(getLogin.headers.get('allow'), 'POST');

    const getPush = await srv.request('GET', `${API}/sync/push`);
    assert.equal(getPush.status, 405);
    assert.equal(getPush.headers.get('allow'), 'POST');

    const deleteHealth = await srv.request('DELETE', `${API}/health`);
    assert.equal(deleteHealth.status, 405);
    assert.equal(deleteHealth.json.error.code, 'method_not_allowed');
  });
});
