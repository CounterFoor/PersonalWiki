import crypto from 'node:crypto';
import { promisify } from 'node:util';
import { HttpError } from './errors.mjs';
import { withTransaction } from './db.mjs';
import { validateRegisterInput, validateLoginInput } from './validate.mjs';

const scryptAsync = promisify(crypto.scrypt);

/* Protocol section 11: scrypt N=16384, r=8, p=1, 64-byte key, 16-byte salt. */
const SCRYPT_OPTIONS = { N: 16384, r: 8, p: 1, maxmem: 64 * 1024 * 1024 };
const SCRYPT_KEYLEN = 64;
const SALT_BYTES = 16;
const TOKEN_BYTES = 32; // -> 64 lowercase hex chars

/*
 * A fixed well-formed hash used when the username does not exist, so that
 * "unknown user" and "wrong password" cost about the same scrypt work.
 */
const DUMMY_PASSWORD_HASH =
  'scrypt$' + '00'.repeat(SALT_BYTES) + '$' + '00'.repeat(SCRYPT_KEYLEN);

/**
 * Hash a password: returns `scrypt$<saltHex>$<hashHex>`.
 * @param {string} password
 * @returns {Promise<string>}
 */
export async function hashPassword(password) {
  const salt = crypto.randomBytes(SALT_BYTES);
  const derived = await scryptAsync(password, salt, SCRYPT_KEYLEN, SCRYPT_OPTIONS);
  return `scrypt$${salt.toString('hex')}$${derived.toString('hex')}`;
}

/**
 * Verify a password against a stored `scrypt$<saltHex>$<hashHex>` string,
 * comparing in constant time.
 * @param {string} password
 * @param {string} stored
 * @returns {Promise<boolean>}
 */
export async function verifyPassword(password, stored) {
  if (typeof stored !== 'string') return false;
  const parts = stored.split('$');
  if (parts.length !== 3 || parts[0] !== 'scrypt') return false;
  const [, saltHex, hashHex] = parts;
  if (!/^[0-9a-f]+$/i.test(saltHex) || !/^[0-9a-f]+$/i.test(hashHex)) return false;
  const salt = Buffer.from(saltHex, 'hex');
  const expected = Buffer.from(hashHex, 'hex');
  if (salt.length === 0 || expected.length === 0) return false;
  const derived = await scryptAsync(password, salt, expected.length, SCRYPT_OPTIONS);
  if (derived.length !== expected.length) return false;
  return crypto.timingSafeEqual(derived, expected);
}

/** Generate an opaque bearer token: 32 random bytes as 64 lowercase hex chars. */
export function generateToken() {
  return crypto.randomBytes(TOKEN_BYTES).toString('hex');
}

/** SHA-256 hex digest of a token. Only this digest is stored in the database. */
export function hashToken(token) {
  return crypto.createHash('sha256').update(token, 'utf8').digest('hex');
}

/**
 * Simple in-memory login failure limiter.
 * After `maxFailures` failures within `windowMs` for a key (username+ip),
 * further attempts are refused with 429 until the window slides past the
 * oldest failures. A successful login clears the key.
 */
export function createRateLimiter({
  maxFailures = 10,
  windowMs = 15 * 60 * 1000,
  maxKeys = 10000,
  now = () => Date.now(),
} = {}) {
  const failures = new Map(); // key -> ascending array of failure timestamps

  function live(key, t) {
    const list = failures.get(key);
    if (!list) return [];
    let start = 0;
    while (start < list.length && t - list[start] >= windowMs) start += 1;
    if (start === 0) return list;
    const trimmed = list.slice(start);
    if (trimmed.length === 0) failures.delete(key);
    else failures.set(key, trimmed);
    return trimmed;
  }

  function sweep(t) {
    for (const key of [...failures.keys()]) live(key, t);
    while (failures.size > maxKeys) {
      const oldest = failures.keys().next().value;
      failures.delete(oldest);
    }
  }

  return {
    isLimited(key) {
      return live(key, now()).length >= maxFailures;
    },
    recordFailure(key) {
      const t = now();
      const list = live(key, t);
      list.push(t);
      failures.set(key, list);
      if (failures.size > maxKeys) sweep(t);
    },
    reset(key) {
      failures.delete(key);
    },
    clear() {
      failures.clear();
    },
  };
}

function isUniqueConstraintError(err) {
  if (!err) return false;
  if (typeof err.errcode === 'number' && (err.errcode & 0xff) === 19) return true; // SQLITE_CONSTRAINT
  return /UNIQUE constraint failed/i.test(String(err.message || ''));
}

/**
 * Create the auth service bound to one database connection.
 */
export function createAuthService({ db, tokenTtlMs, limiter }) {
  const stmts = {
    findUserByUsername: db.prepare(
      'SELECT id, username, password_hash, created_at FROM users WHERE username = ?',
    ),
    insertUser: db.prepare(
      'INSERT INTO users (id, username, password_hash, created_at) VALUES (?, ?, ?, ?)',
    ),
    insertUserState: db.prepare('INSERT INTO user_state (user_id, seq) VALUES (?, 0)'),
    insertSession: db.prepare(
      'INSERT INTO sessions (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)',
    ),
    deleteSession: db.prepare('DELETE FROM sessions WHERE token_hash = ?'),
    deleteExpiredSessions: db.prepare('DELETE FROM sessions WHERE expires_at <= ?'),
    deleteExpiredUserSessions: db.prepare('DELETE FROM sessions WHERE user_id = ? AND expires_at <= ?'),
    findSession: db.prepare(
      `SELECT s.user_id AS user_id, s.expires_at AS expires_at,
              u.id AS id, u.username AS username, u.created_at AS created_at
         FROM sessions s JOIN users u ON u.id = s.user_id
        WHERE s.token_hash = ?`,
    ),
  };

  function createSession(userId, now) {
    const token = generateToken();
    stmts.insertSession.run(hashToken(token), userId, now, now + tokenTtlMs);
    return token;
  }

  return {
    /**
     * POST /api/v1/auth/register
     * @returns {Promise<{token: string, user: {id: string, username: string, createdAt: number}}>}
     */
    async register(body) {
      const { username, password } = validateRegisterInput(body);
      const normalized = username.toLowerCase();
      if (stmts.findUserByUsername.get(normalized)) {
        throw new HttpError(409, 'username_taken', 'Username is already taken');
      }
      const passwordHash = await hashPassword(password);
      // Another request may have registered the same username while scrypt ran.
      if (stmts.findUserByUsername.get(normalized)) {
        throw new HttpError(409, 'username_taken', 'Username is already taken');
      }
      const id = crypto.randomUUID();
      const now = Date.now();
      let token;
      try {
        withTransaction(db, () => {
          stmts.deleteExpiredSessions.run(now);
          stmts.insertUser.run(id, normalized, passwordHash, now);
          stmts.insertUserState.run(id);
          token = createSession(id, now);
        });
      } catch (err) {
        if (isUniqueConstraintError(err)) {
          throw new HttpError(409, 'username_taken', 'Username is already taken');
        }
        throw err;
      }
      return { token, user: { id, username: normalized, createdAt: now } };
    },

    /**
     * POST /api/v1/auth/login
     * @param {unknown} body
     * @param {string} ip client address used for the failure limiter
     */
    async login(body, ip) {
      const { username, password } = validateLoginInput(body);
      const normalized = username.toLowerCase();
      const limiterKey = `${normalized}|${ip || 'unknown'}`;
      if (limiter.isLimited(limiterKey)) {
        throw new HttpError(429, 'too_many_attempts', 'Too many login attempts, please try again later');
      }
      const row = stmts.findUserByUsername.get(normalized);
      const ok = await verifyPassword(password, row ? row.password_hash : DUMMY_PASSWORD_HASH);
      if (!row || !ok) {
        limiter.recordFailure(limiterKey);
        throw new HttpError(401, 'invalid_credentials', 'Invalid username or password');
      }
      limiter.reset(limiterKey);
      const now = Date.now();
      let token;
      withTransaction(db, () => {
        stmts.deleteExpiredUserSessions.run(row.id, now);
        token = createSession(row.id, now);
      });
      return {
        token,
        user: { id: row.id, username: row.username, createdAt: row.created_at },
      };
    },

    /**
     * Resolve the bearer token on a request to a user, or throw 401 unauthorized.
     * @param {import('node:http').IncomingMessage} req
     */
    authenticate(req) {
      const token = extractBearerToken(req);
      if (!token) {
        throw new HttpError(401, 'unauthorized', 'Missing or invalid token', {
          'WWW-Authenticate': 'Bearer',
        });
      }
      const tokenHash = hashToken(token);
      const row = stmts.findSession.get(tokenHash);
      const now = Date.now();
      if (!row || row.expires_at <= now) {
        throw new HttpError(401, 'unauthorized', 'Missing or invalid token', {
          'WWW-Authenticate': 'Bearer',
        });
      }
      return {
        id: row.id,
        username: row.username,
        createdAt: row.created_at,
        tokenHash,
      };
    },

    /** POST /api/v1/auth/logout: revoke only the presented token. */
    logout(req) {
      const user = this.authenticate(req);
      stmts.deleteSession.run(user.tokenHash);
      return { ok: true };
    },

    /** GET /api/v1/auth/me */
    me(req) {
      const user = this.authenticate(req);
      return { user: { id: user.id, username: user.username, createdAt: user.createdAt } };
    },
  };
}

/**
 * Extract the token from `Authorization: Bearer <token>`. Returns null when
 * the header is missing or not a bearer header.
 */
export function extractBearerToken(req) {
  const header = req.headers['authorization'];
  if (typeof header !== 'string') return null;
  const match = /^Bearer[ \t]+([A-Za-z0-9._~+/=-]+)\s*$/i.exec(header.trim());
  return match ? match[1] : null;
}
