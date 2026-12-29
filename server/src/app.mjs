import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { HttpError } from './errors.mjs';
import { openDatabase } from './db.mjs';
import { createAuthService, createRateLimiter } from './auth.mjs';
import { createSyncService } from './sync.mjs';
import { createStaticHandler } from './static.mjs';
import { validatePushBody } from './validate.mjs';

export const SERVICE_NAME = 'plume-cloud';
export const SERVICE_VERSION = '1.0.0';

/** Hard limit on any request body (protocol section 7). */
export const MAX_BODY_BYTES = 32 * 1024 * 1024;
export const DEFAULT_PULL_LIMIT = 500;
export const MAX_PULL_LIMIT = 2000;
export const DEFAULT_TOKEN_TTL_DAYS = 30;
export const MS_PER_DAY = 24 * 60 * 60 * 1000;

const HERE = path.dirname(fileURLToPath(import.meta.url));
export const SERVER_DIR = path.resolve(HERE, '..');
export const REPO_DIR = path.resolve(SERVER_DIR, '..');
export const DEFAULT_WEB_DIR = path.resolve(REPO_DIR, 'web');
export const DEFAULT_DB_PATH = path.resolve(SERVER_DIR, 'data', 'plume-cloud.db');

const CORS_HEADERS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'Content-Type, Authorization',
  'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
};

/* Route table: pathname -> { method -> handler }. Anything else under /api is 404/405. */
const API_PREFIX = '/api';

function apiRoutes(deps) {
  return {
    '/api/v1/health': {
      GET: async (req, res) => {
        sendJson(res, 200, { ok: true, service: SERVICE_NAME, version: SERVICE_VERSION }, CORS_HEADERS);
      },
    },
    '/api/v1/auth/register': {
      POST: async (req, res) => {
        const body = await readJsonBody(req, deps.maxBodyBytes);
        const result = await deps.auth.register(body);
        sendJson(res, 201, result, CORS_HEADERS);
      },
    },
    '/api/v1/auth/login': {
      POST: async (req, res) => {
        const body = await readJsonBody(req, deps.maxBodyBytes);
        const ip = (req.socket && req.socket.remoteAddress) || 'unknown';
        const result = await deps.auth.login(body, ip);
        sendJson(res, 200, result, CORS_HEADERS);
      },
    },
    '/api/v1/auth/logout': {
      POST: async (req, res) => {
        const result = deps.auth.logout(req);
        sendJson(res, 200, result, CORS_HEADERS);
      },
    },
    '/api/v1/auth/me': {
      GET: async (req, res) => {
        const result = deps.auth.me(req);
        sendJson(res, 200, result, CORS_HEADERS);
      },
    },
    '/api/v1/sync/pull': {
      GET: async (req, res, url) => {
        const user = deps.auth.authenticate(req);
        const since = parseSince(url.searchParams.get('since'));
        const limit = parseLimit(url.searchParams.get('limit'));
        const result = deps.sync.pull(user.id, { since, limit });
        sendJson(res, 200, result, CORS_HEADERS);
      },
    },
    '/api/v1/sync/push': {
      POST: async (req, res) => {
        const user = deps.auth.authenticate(req);
        const body = await readJsonBody(req, deps.maxBodyBytes);
        const changes = validatePushBody(body);
        const result = deps.sync.push(user.id, changes);
        sendJson(res, 200, result, CORS_HEADERS);
      },
    },
  };
}

function sendJson(res, status, payload, headers = {}) {
  const body = Buffer.from(JSON.stringify(payload), 'utf8');
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': String(body.length),
    ...headers,
  });
  res.end(body);
}

function sendApiError(req, res, err) {
  let status = 500;
  let code = 'internal_error';
  let message = 'Internal server error';
  let extra = {};
  if (err instanceof HttpError) {
    status = err.status;
    code = err.code;
    message = err.message;
    if (err.headers) extra = err.headers;
  } else if (res.headersSent) {
    res.destroy();
    return;
  } else {
    // Unexpected failure: report it on stderr without request data.
    console.error('[plume-cloud] internal error:', err && err.stack ? err.stack : err);
  }
  const headers = { ...CORS_HEADERS, ...extra };
  // If the request body was not consumed (e.g. early 401 or 413), close the
  // connection so the unread bytes cannot be mistaken for the next request.
  if (!req.complete) headers.Connection = 'close';
  sendJson(res, status, { error: { code, message } }, headers);
}

/**
 * Read and parse a JSON request body with a hard size cap.
 * @param {import('node:http').IncomingMessage} req
 * @param {number} limit
 */
function readJsonBody(req, limit) {
  return new Promise((resolve, reject) => {
    const tooLarge = () =>
      new HttpError(413, 'payload_too_large', 'Request body exceeds the 32 MiB limit');
    const declared = req.headers['content-length'];
    let overLimit = false;
    if (declared !== undefined) {
      const declaredBytes = Number(declared);
      if (Number.isFinite(declaredBytes) && declaredBytes > limit) {
        // Keep draining the oversized body instead of cutting the connection:
        // many HTTP clients (fetch/undici) report ECONNRESET when the server
        // answers before the request body was fully sent. We reply 413 once
        // the upload has been drained, without ever buffering it.
        overLimit = true;
      }
    }
    const chunks = [];
    let total = 0;
    let settled = false;
    req.on('data', (chunk) => {
      if (settled) return;
      if (overLimit) return; // drain, do not buffer
      total += chunk.length;
      if (total > limit) {
        overLimit = true;
        chunks.length = 0;
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (settled) return;
      settled = true;
      if (overLimit) {
        reject(tooLarge());
        return;
      }
      const raw = Buffer.concat(chunks).toString('utf8');
      if (raw.trim() === '') {
        reject(new HttpError(400, 'invalid_request', 'Request body must be valid JSON'));
        return;
      }
      let parsed;
      try {
        parsed = JSON.parse(raw);
      } catch {
        reject(new HttpError(400, 'invalid_request', 'Request body must be valid JSON'));
        return;
      }
      resolve(parsed);
    });
    req.on('error', (err) => {
      if (settled) return;
      settled = true;
      reject(new HttpError(400, 'invalid_request', 'Failed to read request body'));
    });
  });
}

function parseSince(raw) {
  if (raw === null || raw === '') return 0;
  if (!/^\d+$/.test(raw)) {
    throw new HttpError(400, 'invalid_request', 'since must be a non-negative integer');
  }
  const value = Number(raw);
  if (!Number.isSafeInteger(value)) {
    throw new HttpError(400, 'invalid_request', 'since is out of range');
  }
  return value;
}

function parseLimit(raw) {
  if (raw === null || raw === '') return DEFAULT_PULL_LIMIT;
  if (!/^\d+$/.test(raw)) {
    throw new HttpError(400, 'invalid_request', 'limit must be a positive integer');
  }
  const value = Number(raw);
  if (!Number.isSafeInteger(value) || value < 1) {
    throw new HttpError(400, 'invalid_request', 'limit must be a positive integer');
  }
  return Math.min(value, MAX_PULL_LIMIT);
}

/**
 * Create the application: database, services, static handler and HTTP server.
 *
 * @param {object} [options]
 * @param {string} [options.dbPath] SQLite file path (":memory:" also works)
 * @param {string} [options.webDir] directory holding the static web client
 * @param {number} [options.tokenTtlDays] session lifetime in days (default 30)
 * @param {number} [options.tokenTtlMs] session lifetime in ms (takes precedence)
 * @param {{maxFailures?: number, windowMs?: number}} [options.rateLimit]
 * @param {number} [options.maxBodyBytes]
 */
export function createApp(options = {}) {
  const dbPath = options.dbPath ?? DEFAULT_DB_PATH;
  const webDir = options.webDir ?? DEFAULT_WEB_DIR;
  const tokenTtlMs =
    options.tokenTtlMs ??
    (options.tokenTtlDays ?? DEFAULT_TOKEN_TTL_DAYS) * MS_PER_DAY;
  const maxBodyBytes = options.maxBodyBytes ?? MAX_BODY_BYTES;

  const db = openDatabase(dbPath);
  const limiter = createRateLimiter(options.rateLimit ?? {});
  const auth = createAuthService({ db, tokenTtlMs, limiter });
  const sync = createSyncService({ db });
  const staticHandler = createStaticHandler({ webDir });
  const routes = apiRoutes({ auth, sync, maxBodyBytes });

  async function handleApi(req, res, url) {
    const pathname = url.pathname;
    if (req.method === 'OPTIONS') {
      res.writeHead(204, { ...CORS_HEADERS, 'Access-Control-Max-Age': '86400' });
      res.end();
      return;
    }
    const route = routes[pathname];
    if (!route) {
      // Unknown route under /api: always JSON 404. A method mismatch on an
      // unknown path is still a missing route, so 404 wins here.
      throw new HttpError(404, 'not_found', 'Route not found', CORS_HEADERS);
    }
    const handler = route[req.method];
    if (!handler) {
      const allow = Object.keys(route).join(', ');
      throw new HttpError(405, 'method_not_allowed', 'Method not allowed', {
        ...CORS_HEADERS,
        Allow: allow,
      });
    }
    await handler(req, res, url);
  }

  const server = http.createServer((req, res) => {
    let url;
    try {
      const rawUrl = typeof req.url === 'string' && req.url ? req.url : '/';
      url = new URL(rawUrl, 'http://localhost');
    } catch {
      sendJson(res, 400, { error: { code: 'invalid_request', message: 'Malformed request URL' } });
      return;
    }
    const isApi = url.pathname === API_PREFIX || url.pathname.startsWith(`${API_PREFIX}/`);

    if (isApi) {
      handleApi(req, res, url).catch((err) => {
        if (res.headersSent) {
          res.destroy();
          return;
        }
        sendApiError(req, res, err);
      });
      return;
    }

    staticHandler
      .serve(req, res, url.pathname)
      .catch((err) => {
        if (res.headersSent) {
          res.destroy();
          return;
        }
        if (err instanceof HttpError) {
          const headers = { ...(err.headers || {}) };
          if (!req.complete) headers.Connection = 'close';
          sendJson(res, err.status, { error: { code: err.code, message: err.message } }, headers);
        } else {
          console.error('[plume-cloud] internal error:', err && err.stack ? err.stack : err);
          sendJson(res, 500, { error: { code: 'internal_error', message: 'Internal server error' } });
        }
      });
  });

  function close() {
    try {
      db.close();
    } catch {
      /* already closed */
    }
  }

  return { server, db, auth, sync, limiter, webDir, dbPath, close };
}

/**
 * Create the app and start listening.
 *
 * @param {object} [options] createApp options plus `host` and `port`
 * @returns {Promise<{server: import('node:http').Server, host: string, port: number, url: string, close: () => Promise<void>, app: object}>}
 */
export async function startServer(options = {}) {
  const host = options.host ?? '127.0.0.1';
  const port = options.port ?? 8787;
  const app = createApp(options);

  await new Promise((resolve, reject) => {
    const onError = (err) => reject(err);
    app.server.once('error', onError);
    try {
      app.server.listen(port, host, () => {
        app.server.removeListener('error', onError);
        resolve();
      });
    } catch (err) {
      app.server.removeListener('error', onError);
      reject(err);
    }
  }).catch((err) => {
    app.close();
    throw err;
  });

  const address = app.server.address();
  const actualPort = address && typeof address === 'object' ? address.port : port;
  const urlHost = host === '0.0.0.0' || host === '::' ? '127.0.0.1' : host;

  let closed = false;
  async function close() {
    if (closed) return;
    closed = true;
    await new Promise((resolve) => {
      app.server.close(() => resolve());
      // Drop idle keep-alive sockets so close() resolves promptly.
      if (typeof app.server.closeIdleConnections === 'function') {
        app.server.closeIdleConnections();
      }
    });
    app.close();
  }

  return {
    server: app.server,
    app,
    host,
    port: actualPort,
    url: `http://${urlHost}:${actualPort}`,
    close,
  };
}
