// Test helpers: an in-memory fake of the Plume Cloud Sync server that follows
// docs/cloud-sync-protocol.md (sections 6–8). Pure Node, no DOM.
// Each user has their own tables and their own per-user `seq` sequence.

import { KINDS, KEY_FIELD, serializeRecord, normalizeRecord, checkRecord } from '../src/records.js';

const enc = new TextEncoder();

function jsonResponse(status, body) {
  const text = JSON.stringify(body);
  return {
    ok: status >= 200 && status < 300,
    status,
    async text() { return text; },
    async json() { return JSON.parse(text); },
  };
}

function err(status, code, message) {
  return jsonResponse(status, { error: { code, message } });
}

function fieldsEqual(kind, a, b) {
  try {
    return JSON.stringify(serializeRecord(kind, a)) === JSON.stringify(serializeRecord(kind, b));
  } catch {
    return false;
  }
}

function emptyTables() {
  return { notes: new Map(), pages: new Map(), sources: new Map(), topics: new Map() };
}

export class FakeServer {
  constructor({ origin = 'http://localhost:8787' } = {}) {
    this.origin = origin;
    this.users = new Map(); // lower username -> {id, username, password, createdAt}
    this.tokens = new Map(); // token -> lower username
    this.userData = new Map(); // user id -> {tables, seq}
    this.userSeq = 0;
    this.tokenSeq = 0;
    this.calls = [];
    this.failNext = []; // [{method, path, status, body}] consumed FIFO on match
    this.fail = null; // (method, path, ctx) => falsy | {status, body}
    this.beforeHandle = null; // async (method, path, ctx) => void
    this.lastPushBody = null;
    this.active = 0;
    this.maxActive = 0;
    this.healthCalls = 0;
    this.registerCalls = 0;
    this.loginCalls = 0;
    this.pushCalls = 0;
    this.pullCalls = 0;
    this.fetch = (url, init) => this.handle(url, init);
  }

  addUser(username, password = 'password123') {
    const lower = username.toLowerCase();
    if (this.users.has(lower)) return this.users.get(lower);
    this.userSeq += 1;
    const user = { id: `u-${this.userSeq}`, username, password, createdAt: Date.now() };
    this.users.set(lower, user);
    return user;
  }

  _dataFor(username) {
    const user = this.addUser(username);
    if (!this.userData.has(user.id)) this.userData.set(user.id, { tables: emptyTables(), seq: 0 });
    return this.userData.get(user.id);
  }

  issueToken(lower) {
    this.tokenSeq += 1;
    const token = `tok-${this.tokenSeq}-${Math.random().toString(16).slice(2, 10)}`;
    this.tokens.set(token, lower);
    return token;
  }

  /** Seed a server-side record directly (simulates another client of that user). */
  seed(kind, record, username = 'alice') {
    const data = this._dataFor(username);
    data.seq += 1;
    data.tables[kind].set(record[KEY_FIELD[kind]], { ...record, seq: data.seq });
    return data.seq;
  }

  get(kind, key, username = 'alice') {
    const lower = username.toLowerCase();
    const user = this.users.get(lower);
    if (!user) return null;
    const data = this.userData.get(user.id);
    if (!data) return null;
    return data.tables[kind].get(key) || null;
  }

  revokeAllTokens() {
    this.tokens.clear();
  }

  async handle(url, init = {}) {
    const method = (init.method || 'GET').toUpperCase();
    const raw = String(url);
    const parsed = new URL(raw, this.origin);
    const path = parsed.pathname;
    const ctx = { url: raw, method, path, query: parsed.searchParams, headers: init.headers || {}, body: init.body, raw };
    this.active += 1;
    this.maxActive = Math.max(this.maxActive, this.active);
    try {
      if (this.beforeHandle) await this.beforeHandle(method, path, ctx);
      let body = null;
      if (typeof init.body === 'string' && init.body.length) {
        try { body = JSON.parse(init.body); } catch { return err(400, 'invalid_json', 'invalid json'); }
      }
      this.calls.push({ method, path, query: parsed.searchParams, body, token: this._token(init.headers) });

      const injected = this._consumeFailure(method, path, { body, headers: init.headers });
      if (injected) return injected;

      if (path === '/api/v1/health' && method === 'GET') {
        this.healthCalls += 1;
        return jsonResponse(200, { ok: true, service: 'plume-cloud', version: '1.0.0' });
      }
      if (path === '/api/v1/auth/register' && method === 'POST') return this._register(body);
      if (path === '/api/v1/auth/login' && method === 'POST') return this._login(body);
      if (path === '/api/v1/auth/logout' && method === 'POST') return this._logout(init.headers);
      if (path === '/api/v1/auth/me' && method === 'GET') {
        const user = this._auth(init.headers);
        if (!user) return err(401, 'unauthorized', 'Authentication required');
        return jsonResponse(200, { user: this._publicUser(user) });
      }
      if (path === '/api/v1/sync/push' && method === 'POST') {
        const user = this._auth(init.headers);
        if (!user) return err(401, 'unauthorized', 'Authentication required');
        return this._push(user, body, raw);
      }
      if (path === '/api/v1/sync/pull' && method === 'GET') {
        const user = this._auth(init.headers);
        if (!user) return err(401, 'unauthorized', 'Authentication required');
        return this._pull(user, parsed.searchParams);
      }
      return err(404, 'not_found', 'Not found');
    } finally {
      this.active -= 1;
    }
  }

  _token(headers) {
    const key = Object.keys(headers || {}).find((k) => k.toLowerCase() === 'authorization');
    const value = key ? headers[key] : '';
    if (typeof value === 'string' && value.startsWith('Bearer ')) return value.slice(7);
    return null;
  }

  _auth(headers) {
    const token = this._token(headers);
    if (!token) return null;
    const lower = this.tokens.get(token);
    if (!lower) return null;
    return this.users.get(lower) || null;
  }

  _publicUser(user) {
    return { id: user.id, username: user.username, createdAt: user.createdAt };
  }

  _consumeFailure(method, path, ctx) {
    if (this.fail) {
      const custom = this.fail(method, path, ctx);
      if (custom) {
        return jsonResponse(custom.status, custom.body || { error: { code: 'injected', message: 'injected failure' } });
      }
    }
    const idx = this.failNext.findIndex((f) => f.method === method && f.path === path);
    if (idx === -1) return null;
    const f = this.failNext.splice(idx, 1)[0];
    const status = f.status;
    const errorBody = status === 401
      ? { error: { code: 'unauthorized', message: 'Authentication required' } }
      : f.body || { error: { code: 'injected_error', message: 'injected failure' } };
    return jsonResponse(status, errorBody);
  }

  _register(body) {
    this.registerCalls += 1;
    const username = body && typeof body.username === 'string' ? body.username : '';
    const password = body && typeof body.password === 'string' ? body.password : '';
    if (!/^[A-Za-z0-9_.-]{3,64}$/.test(username) || password.length < 8 || password.length > 256) {
      return err(400, 'invalid_request', 'Invalid username or password');
    }
    if (this.users.has(username.toLowerCase())) return err(409, 'username_taken', 'Username already taken');
    const user = this.addUser(username, password);
    const token = this.issueToken(username.toLowerCase());
    return jsonResponse(201, { token, user: this._publicUser(user) });
  }

  _login(body) {
    this.loginCalls += 1;
    const username = body && typeof body.username === 'string' ? body.username : '';
    const password = body && typeof body.password === 'string' ? body.password : '';
    const user = this.users.get(username.toLowerCase());
    if (!user || user.password !== password) return err(401, 'invalid_credentials', 'Invalid credentials');
    const token = this.issueToken(username.toLowerCase());
    return jsonResponse(200, { token, user: this._publicUser(user) });
  }

  _logout(headers) {
    const token = this._token(headers);
    if (token) this.tokens.delete(token);
    return jsonResponse(200, { ok: true });
  }

  _push(user, body) {
    this.pushCalls += 1;
    this.lastPushBody = body;
    const bytes = enc.encode(JSON.stringify(body || {})).length;
    if (bytes > 32 * 1024 * 1024) return err(413, 'payload_too_large', 'Payload too large');
    const changes = body && body.changes && typeof body.changes === 'object' ? body.changes : {};
    let total = 0;
    for (const kind of KINDS) {
      const list = changes[kind] === undefined ? [] : changes[kind];
      if (!Array.isArray(list)) return err(400, 'invalid_record', `changes.${kind} must be an array`);
      total += list.length;
    }
    if (total > 1000) return err(400, 'too_many_changes', 'Too many changes in one request');

    // All-or-nothing validation.
    for (const kind of KINDS) {
      const list = changes[kind] === undefined ? [] : changes[kind];
      for (let i = 0; i < list.length; i++) {
        const check = checkRecord(kind, list[i]);
        if (!check.ok) return err(400, 'invalid_record', `changes.${kind}[${i}]: ${check.errors.join('; ')}`);
      }
    }

    const data = this._dataFor(user.username);
    const conflicts = { notes: [], pages: [], sources: [], topics: [] };
    let applied = 0;
    for (const kind of KINDS) {
      const list = changes[kind] === undefined ? [] : changes[kind];
      const field = KEY_FIELD[kind];
      for (const incoming of list) {
        const key = incoming[field];
        const existing = data.tables[kind].get(key);
        if (!existing) {
          data.seq += 1;
          data.tables[kind].set(key, { ...normalizeRecord(kind, incoming), seq: data.seq });
          applied += 1;
        } else if (incoming.updatedAt > existing.updatedAt) {
          data.seq += 1;
          data.tables[kind].set(key, { ...normalizeRecord(kind, incoming), seq: data.seq });
          applied += 1;
        } else if (incoming.updatedAt < existing.updatedAt) {
          conflicts[kind].push(existing);
        } else if (fieldsEqual(kind, incoming, existing)) {
          applied += 1; // idempotent no-op, not a conflict
        } else {
          conflicts[kind].push(existing);
        }
      }
    }
    return jsonResponse(200, { cursor: data.seq, applied, conflicts });
  }

  _pull(user, query) {
    this.pullCalls += 1;
    const data = this._dataFor(user.username);
    const since = Number.parseInt(query.get('since') || '0', 10);
    const sinceVal = Number.isNaN(since) ? 0 : since;
    const limitRaw = Number.parseInt(query.get('limit') || '500', 10);
    const limit = Math.min(2000, Math.max(1, Number.isNaN(limitRaw) ? 500 : limitRaw));
    const all = [];
    for (const kind of KINDS) {
      for (const rec of data.tables[kind].values()) all.push({ kind, rec });
    }
    all.sort((a, b) => a.rec.seq - b.rec.seq);
    const after = all.filter((x) => x.rec.seq > sinceVal);
    const page = after.slice(0, limit);
    const result = {
      cursor: page.length ? page[page.length - 1].rec.seq : sinceVal,
      hasMore: after.length > limit,
      notes: [], pages: [], sources: [], topics: [],
    };
    for (const { kind, rec } of page) result[kind].push(rec);
    return jsonResponse(200, result);
  }
}

export function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}
