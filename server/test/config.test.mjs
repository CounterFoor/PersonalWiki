import test from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { readConfig } from '../src/main.mjs';
import {
  DEFAULT_DB_PATH,
  DEFAULT_WEB_DIR,
  SERVER_DIR,
  REPO_DIR,
  MS_PER_DAY,
} from '../src/app.mjs';
import { withServer, registerUser } from '../test-support/helpers.mjs';

test('readConfig: defaults match the protocol and point into the server directory', () => {
  const config = readConfig({});
  assert.equal(config.host, '127.0.0.1');
  assert.equal(config.port, 8787);
  assert.equal(config.tokenTtlDays, 30);
  assert.equal(config.dbPath, DEFAULT_DB_PATH);
  assert.equal(config.webDir, DEFAULT_WEB_DIR);

  assert.equal(DEFAULT_DB_PATH, path.resolve(SERVER_DIR, 'data', 'plume-cloud.db'));
  assert.equal(DEFAULT_DB_PATH.endsWith(path.join('server', 'data', 'plume-cloud.db')), true);
  assert.equal(DEFAULT_WEB_DIR, path.resolve(REPO_DIR, 'web'));
  assert.equal(DEFAULT_WEB_DIR, path.resolve(SERVER_DIR, '..', 'web'));
  assert.equal(path.basename(REPO_DIR), 'PersonalWiki');
});

test('readConfig: environment variables override every setting', () => {
  const dbFile = path.join(os.tmpdir(), 'plume-cfg', 'custom.db');
  const webDir = path.join(os.tmpdir(), 'plume-cfg', 'web-custom');
  const config = readConfig({
    PLUME_CLOUD_HOST: '0.0.0.0',
    PLUME_CLOUD_PORT: '9876',
    PLUME_CLOUD_DB: dbFile,
    PLUME_CLOUD_WEB_DIR: webDir,
    PLUME_CLOUD_TOKEN_TTL_DAYS: '7',
  });
  assert.deepEqual(config, {
    host: '0.0.0.0',
    port: 9876,
    dbPath: path.resolve(dbFile),
    webDir: path.resolve(webDir),
    tokenTtlDays: 7,
  });

  // Relative paths are resolved against the working directory; port 0 is allowed.
  const relative = readConfig({
    PLUME_CLOUD_PORT: '0',
    PLUME_CLOUD_DB: path.join('.', 'some-dir', 'db.sqlite'),
    PLUME_CLOUD_WEB_DIR: path.join('.', 'some-web'),
    PLUME_CLOUD_TOKEN_TTL_DAYS: '0.5',
  });
  assert.equal(relative.port, 0);
  assert.equal(relative.dbPath, path.resolve('some-dir', 'db.sqlite'));
  assert.equal(relative.webDir, path.resolve('some-web'));
  assert.equal(relative.tokenTtlDays, 0.5);

  // Empty values behave like unset.
  const empty = readConfig({ PLUME_CLOUD_PORT: '', PLUME_CLOUD_TOKEN_TTL_DAYS: '' });
  assert.equal(empty.port, 8787);
  assert.equal(empty.tokenTtlDays, 30);
});

test('readConfig: invalid port or token TTL throws', () => {
  for (const badPort of ['abc', '-1', '70000', '12.5', '80 80']) {
    assert.throws(() => readConfig({ PLUME_CLOUD_PORT: badPort }), /PLUME_CLOUD_PORT/, badPort);
  }
  for (const badTtl of ['0', '-3', 'abc', '7d']) {
    assert.throws(() => readConfig({ PLUME_CLOUD_TOKEN_TTL_DAYS: badTtl }), /PLUME_CLOUD_TOKEN_TTL_DAYS/, badTtl);
  }
});

test('tokenTtlDays option controls session lifetime', async () => {
  await withServer({ tokenTtlDays: 7 }, async (srv) => {
    const reg = await registerUser(srv, 'ttl-days');
    const session = srv.app.db.prepare('SELECT * FROM sessions WHERE user_id = ?').get(reg.user.id);
    assert.equal(session.expires_at - session.created_at, 7 * MS_PER_DAY);
  });
});

test('direct invocation: `node src/main.mjs` starts, logs one startup line, serves, and stops on signal', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'plume-cloud-live-'));
  const mainPath = path.join(SERVER_DIR, 'src', 'main.mjs');
  const dbPath = path.join(dir, 'nested', 'live.db');
  const webDir = path.join(dir, 'no-web-here');

  const child = spawn(process.execPath, [mainPath], {
    env: {
      ...process.env,
      PLUME_CLOUD_HOST: '127.0.0.1',
      PLUME_CLOUD_PORT: '0',
      PLUME_CLOUD_DB: dbPath,
      PLUME_CLOUD_WEB_DIR: webDir,
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  let stdout = '';
  let stderr = '';
  child.stdout.setEncoding('utf8');
  child.stderr.setEncoding('utf8');
  child.stderr.on('data', (chunk) => {
    stderr += chunk;
  });

  try {
    const port = await new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        reject(new Error(`timed out waiting for startup line; stdout=${stdout} stderr=${stderr}`));
      }, 15_000);
      child.stdout.on('data', (chunk) => {
        stdout += chunk;
        const match = /listening on http:\/\/127\.0\.0\.1:(\d+)/.exec(stdout);
        if (match) {
          clearTimeout(timer);
          resolve(Number(match[1]));
        }
      });
      child.once('exit', (code, signal) => {
        clearTimeout(timer);
        reject(new Error(`server exited early code=${code} signal=${signal} stderr=${stderr}`));
      });
    });

    assert.ok(port > 0);
    const base = `http://127.0.0.1:${port}`;

    const health = await fetch(`${base}/api/v1/health`);
    assert.equal(health.status, 200);
    assert.deepEqual(await health.json(), { ok: true, service: 'plume-cloud', version: '1.0.0' });

    const root = await fetch(`${base}/`);
    assert.equal(root.status, 200);
    assert.ok((await root.text()).includes('Plume Cloud'));

    const reg = await fetch(`${base}/api/v1/auth/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'live-smoke', password: 'live-password-1' }),
    });
    assert.equal(reg.status, 201);
    const { token } = await reg.json();
    assert.match(token, /^[0-9a-f]{64}$/);

    const pushed = await fetch(`${base}/api/v1/sync/push`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
      body: JSON.stringify({
        changes: {
          notes: [{ id: 'live-note', title: 'Live', content: 'ok', tags: [], updatedAt: 10, deleted: false }],
        },
      }),
    });
    assert.equal(pushed.status, 200);
    assert.equal((await pushed.json()).applied, 1);

    const pulled = await fetch(`${base}/api/v1/sync/pull?since=0`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    assert.equal(pulled.status, 200);
    const pullBody = await pulled.json();
    assert.equal(pullBody.notes.length, 1);
    assert.equal(pullBody.notes[0].id, 'live-note');
    assert.equal(pullBody.notes[0].seq, 1);

    // The database file was created under the nested path from the env var.
    assert.ok(fs.existsSync(dbPath));

    // Stop the process (SIGTERM on POSIX; TerminateProcess on Windows).
    child.kill();
    await new Promise((resolve) => {
      if (child.exitCode !== null || child.signalCode !== null) {
        resolve();
        return;
      }
      const timer = setTimeout(() => {
        try {
          child.kill('SIGKILL');
        } catch {
          /* already gone */
        }
        resolve();
      }, 5_000);
      timer.unref();
      child.once('exit', () => {
        clearTimeout(timer);
        resolve();
      });
    });

    // Only the startup line was logged; nothing about passwords or tokens.
    const lines = stdout.split(/\r?\n/).filter((line) => line.trim() !== '');
    assert.equal(lines.length, 1, `expected exactly one startup log line, got: ${JSON.stringify(lines)}`);
    assert.match(lines[0], /listening on http:\/\/127\.0\.0\.1:\d+/);
    assert.ok(lines[0].includes(dbPath));
    for (const secret of ['live-password-1', token, 'Bearer']) {
      assert.ok(!stdout.includes(secret), 'startup log must not contain credentials');
      assert.ok(!stderr.includes(secret), 'stderr must not contain credentials');
    }
  } finally {
    if (child.exitCode === null && child.signalCode === null) {
      try {
        child.kill('SIGKILL');
      } catch {
        /* ignore */
      }
      await new Promise((resolve) => child.once('exit', resolve));
    }
    fs.rmSync(dir, { recursive: true, force: true });
  }
});
