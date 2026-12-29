import { mkdtempSync, rmSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { startServer } from '../src/app.mjs';

export const TEST_PASSWORD = 'correct-horse-1';

/**
 * Start a real server on an ephemeral port with a fresh temp database.
 * `webDir` defaults to a path inside the temp dir that does not exist, so
 * static requests get the placeholder unless a test supplies its own webDir.
 */
export async function createTestServer(options = {}) {
  const dir = mkdtempSync(path.join(os.tmpdir(), 'plume-cloud-test-'));
  const dbPath = path.join(dir, 'data', 'plume-test.db'); // nested: exercises mkdir -p
  const webDir = path.join(dir, 'web-does-not-exist');

  const startOptions = { ...options };
  if (startOptions.dbPath === undefined) startOptions.dbPath = dbPath;
  if (startOptions.webDir === undefined) startOptions.webDir = webDir;
  if (startOptions.port === undefined) startOptions.port = 0;
  if (startOptions.host === undefined) startOptions.host = '127.0.0.1';

  const started = await startServer(startOptions);
  const base = started.url;

  async function request(method, pathname, { token, body, rawBody, headers = {} } = {}) {
    const h = { ...headers };
    if (token !== undefined) h.Authorization = `Bearer ${token}`;
    let payload;
    if (rawBody !== undefined) {
      payload = rawBody;
      if (!Object.keys(h).some((k) => k.toLowerCase() === 'content-type')) {
        h['Content-Type'] = 'application/json';
      }
    } else if (body !== undefined) {
      payload = JSON.stringify(body);
      h['Content-Type'] = 'application/json';
    }
    const res = await fetch(base + pathname, { method, headers: h, body: payload });
    const text = await res.text();
    let json;
    try {
      json = text ? JSON.parse(text) : undefined;
    } catch {
      json = undefined;
    }
    return { status: res.status, headers: res.headers, text, json };
  }

  async function cleanup() {
    try {
      await started.close();
    } finally {
      rmSync(dir, { recursive: true, force: true });
    }
  }

  return { ...started, dir, dbPath, base, request, cleanup };
}

/** Run `fn(srv)` with a fresh test server, always closing it and removing temp files. */
export async function withServer(options, fn) {
  let opts = options;
  let body = fn;
  if (typeof options === 'function') {
    body = options;
    opts = {};
  }
  const srv = await createTestServer(opts);
  try {
    await body(srv);
  } finally {
    await srv.cleanup();
  }
}

/** Register a user and return `{token, user}` (throws if registration fails). */
export async function registerUser(srv, username, password = TEST_PASSWORD) {
  const res = await srv.request('POST', '/api/v1/auth/register', {
    body: { username, password },
  });
  if (res.status !== 201) {
    throw new Error(`register ${username} failed: ${res.status} ${res.text}`);
  }
  return res.json;
}

/** Build a full valid note record. */
export function makeNote(id, overrides = {}) {
  return {
    id,
    title: `Title ${id}`,
    content: `Content of ${id}`,
    tags: ['tag-a', 'tag-b'],
    updatedAt: 1_700_000_000_000,
    deleted: false,
    ...overrides,
  };
}

/** Push `changes` as the given token and return the parsed response. */
export async function push(srv, token, changes) {
  return srv.request('POST', '/api/v1/sync/push', { token, body: { changes } });
}

/** Pull with optional query params and return the parsed response. */
export async function pull(srv, token, params = {}) {
  const qs = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null) qs.set(k, String(v));
  }
  const query = qs.toString();
  return srv.request('GET', `/api/v1/sync/pull${query ? `?${query}` : ''}`, { token });
}
