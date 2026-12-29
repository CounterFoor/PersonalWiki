import { HttpError } from './errors.mjs';

export const KINDS = ['notes', 'pages', 'sources', 'topics'];
export const MAX_PUSH_RECORDS = 1000;

const KB = 1024;
const MB = 1024 * KB;

/** Field caps from protocol section 7. */
export const LIMITS = {
  noteTitle: 4096,
  noteContent: 8 * MB,
  pageBody: 8 * MB,
  sourceContent: 16 * MB,
  description: 1 * MB,
  annotationsText: 1 * MB,
  pagePath: 1024,
  tagCount: 100,
  tagLength: 200,
};

const USERNAME_RE = /^[A-Za-z0-9_.-]{3,64}$/;

/** Thrown for a single invalid sync record; turned into 400 invalid_record. */
export class RecordError extends Error {
  constructor(message) {
    super(message);
    this.name = 'RecordError';
  }
}

export function isPlainObject(value) {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function fail(message) {
  throw new RecordError(message);
}

function stringField(obj, field, label, { maxBytes, maxChars, def = '' } = {}) {
  const value = obj[field];
  if (value === undefined) return def;
  if (typeof value !== 'string') fail(`${label} must be a string`);
  if (maxChars !== undefined && value.length > maxChars) {
    fail(`${label} exceeds ${maxChars} characters`);
  }
  if (maxBytes !== undefined && Buffer.byteLength(value, 'utf8') > maxBytes) {
    fail(`${label} exceeds ${maxBytes} bytes`);
  }
  return value;
}

function booleanField(obj, field, label, def = false) {
  const value = obj[field];
  if (value === undefined) return def;
  if (typeof value !== 'boolean') fail(`${label} must be a boolean`);
  return value;
}

function nonNegativeIntField(obj, field, label, def = 0) {
  const value = obj[field];
  if (value === undefined) return def;
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) {
    fail(`${label} must be a non-negative integer`);
  }
  return value;
}

function tagsField(obj, field = 'tags', label = 'tags') {
  const value = obj[field];
  if (value === undefined) return [];
  if (!Array.isArray(value)) fail(`${label} must be an array of strings`);
  if (value.length > LIMITS.tagCount) fail(`${label} exceeds ${LIMITS.tagCount} entries`);
  const out = [];
  for (let i = 0; i < value.length; i += 1) {
    const tag = value[i];
    if (typeof tag !== 'string') fail(`${label}[${i}] must be a string`);
    if (tag.length > LIMITS.tagLength) fail(`${label}[${i}] exceeds ${LIMITS.tagLength} characters`);
    out.push(tag);
  }
  return out;
}

function keyField(obj, field, label) {
  const value = obj[field];
  if (typeof value !== 'string' || value.length === 0) fail(`${label} must be a non-empty string`);
  return value;
}

/** Common envelope: updatedAt non-negative integer, deleted boolean. */
function syncEnvelope(obj) {
  const updatedAt = obj.updatedAt;
  if (typeof updatedAt !== 'number' || !Number.isSafeInteger(updatedAt) || updatedAt < 0) {
    fail('updatedAt must be a non-negative integer');
  }
  // Protocol section 7: `deleted` must be a boolean, `updatedAt` a
  // non-negative integer. Both are required parts of the envelope.
  const deleted = obj.deleted;
  if (typeof deleted !== 'boolean') fail('deleted must be a boolean');
  return { updatedAt, deleted };
}

function normalizeNote(raw) {
  if (!isPlainObject(raw)) fail('record must be a JSON object');
  const { updatedAt, deleted } = syncEnvelope(raw);
  return {
    id: keyField(raw, 'id', 'id'),
    title: stringField(raw, 'title', 'title', { maxChars: LIMITS.noteTitle }),
    content: stringField(raw, 'content', 'content', { maxBytes: LIMITS.noteContent }),
    tags: tagsField(raw),
    updatedAt,
    deleted,
  };
}

function normalizePage(raw) {
  if (!isPlainObject(raw)) fail('record must be a JSON object');
  const { updatedAt, deleted } = syncEnvelope(raw);
  const pagePath = raw.path;
  if (typeof pagePath !== 'string' || pagePath.length === 0) fail('path must be a non-empty string');
  if (pagePath.length > LIMITS.pagePath) fail(`path exceeds ${LIMITS.pagePath} characters`);
  if (pagePath.startsWith('/')) fail('path must not start with "/"');
  if (pagePath.includes('..')) fail('path must not contain ".."');
  let topicId = raw.topicId;
  if (topicId === undefined) topicId = null;
  if (topicId !== null && typeof topicId !== 'string') fail('topicId must be a string or null');
  return {
    path: pagePath,
    title: stringField(raw, 'title', 'title'),
    description: stringField(raw, 'description', 'description', { maxBytes: LIMITS.description }),
    date: stringField(raw, 'date', 'date'),
    tags: tagsField(raw),
    body: stringField(raw, 'body', 'body', { maxBytes: LIMITS.pageBody }),
    hasFrontmatter: booleanField(raw, 'hasFrontmatter', 'hasFrontmatter', false),
    topicId,
    updatedAt,
    deleted,
  };
}

function normalizeSource(raw) {
  if (!isPlainObject(raw)) fail('record must be a JSON object');
  const { updatedAt, deleted } = syncEnvelope(raw);
  return {
    id: keyField(raw, 'id', 'id'),
    filename: stringField(raw, 'filename', 'filename'),
    fileType: stringField(raw, 'fileType', 'fileType'),
    pageCount: nonNegativeIntField(raw, 'pageCount', 'pageCount', 0),
    content: stringField(raw, 'content', 'content', { maxBytes: LIMITS.sourceContent }),
    annotationsText: stringField(raw, 'annotationsText', 'annotationsText', { maxBytes: LIMITS.annotationsText }),
    tags: tagsField(raw),
    updatedAt,
    deleted,
  };
}

function normalizeTopic(raw) {
  if (!isPlainObject(raw)) fail('record must be a JSON object');
  const { updatedAt, deleted } = syncEnvelope(raw);
  return {
    id: keyField(raw, 'id', 'id'),
    name: stringField(raw, 'name', 'name'),
    description: stringField(raw, 'description', 'description', { maxBytes: LIMITS.description }),
    createdAt: nonNegativeIntField(raw, 'createdAt', 'createdAt', 0),
    lastUsedAt: nonNegativeIntField(raw, 'lastUsedAt', 'lastUsedAt', 0),
    updatedAt,
    deleted,
  };
}

const NORMALIZERS = {
  notes: normalizeNote,
  pages: normalizePage,
  sources: normalizeSource,
  topics: normalizeTopic,
};

/**
 * Validate and canonicalize one record of the given kind.
 * Throws RecordError on any invalid field.
 */
export function normalizeRecord(kind, raw) {
  const normalize = NORMALIZERS[kind];
  if (!normalize) throw new Error(`Unknown kind: ${kind}`);
  return normalize(raw);
}

function tagsEqual(a, b) {
  if (a.length !== b.length) return false;
  for (let i = 0; i < a.length; i += 1) {
    if (a[i] !== b[i]) return false;
  }
  return true;
}

/**
 * Field-for-field equality between two canonical records (seq is not part of
 * a canonical record).
 */
export function recordsEqual(kind, a, b) {
  switch (kind) {
    case 'notes':
      return (
        a.id === b.id &&
        a.title === b.title &&
        a.content === b.content &&
        tagsEqual(a.tags, b.tags) &&
        a.updatedAt === b.updatedAt &&
        a.deleted === b.deleted
      );
    case 'pages':
      return (
        a.path === b.path &&
        a.title === b.title &&
        a.description === b.description &&
        a.date === b.date &&
        tagsEqual(a.tags, b.tags) &&
        a.body === b.body &&
        a.hasFrontmatter === b.hasFrontmatter &&
        a.topicId === b.topicId &&
        a.updatedAt === b.updatedAt &&
        a.deleted === b.deleted
      );
    case 'sources':
      return (
        a.id === b.id &&
        a.filename === b.filename &&
        a.fileType === b.fileType &&
        a.pageCount === b.pageCount &&
        a.content === b.content &&
        a.annotationsText === b.annotationsText &&
        tagsEqual(a.tags, b.tags) &&
        a.updatedAt === b.updatedAt &&
        a.deleted === b.deleted
      );
    case 'topics':
      return (
        a.id === b.id &&
        a.name === b.name &&
        a.description === b.description &&
        a.createdAt === b.createdAt &&
        a.lastUsedAt === b.lastUsedAt &&
        a.updatedAt === b.updatedAt &&
        a.deleted === b.deleted
      );
    default:
      return false;
  }
}

/**
 * Validate an entire push request body. Every record in every kind is checked
 * before anything is written; the first invalid record rejects the batch with
 * 400 invalid_record.
 *
 * @param {unknown} body parsed JSON body
 * @returns {{ notes: object[], pages: object[], sources: object[], topics: object[] }}
 */
export function validatePushBody(body) {
  if (!isPlainObject(body)) {
    throw new HttpError(400, 'invalid_request', 'Request body must be a JSON object');
  }
  const changes = body.changes;
  if (!isPlainObject(changes)) {
    throw new HttpError(400, 'invalid_request', '"changes" must be an object');
  }

  let total = 0;
  for (const kind of KINDS) {
    const list = changes[kind];
    if (list === undefined) continue;
    if (!Array.isArray(list)) {
      throw new HttpError(400, 'invalid_request', `"changes.${kind}" must be an array`);
    }
    total += list.length;
  }
  if (total > MAX_PUSH_RECORDS) {
    throw new HttpError(
      400,
      'too_many_changes',
      `At most ${MAX_PUSH_RECORDS} records are allowed per push request`,
    );
  }

  const normalized = { notes: [], pages: [], sources: [], topics: [] };
  for (const kind of KINDS) {
    const list = changes[kind];
    if (list === undefined) continue;
    for (let i = 0; i < list.length; i += 1) {
      try {
        normalized[kind].push(normalizeRecord(kind, list[i]));
      } catch (err) {
        if (err instanceof RecordError) {
          throw new HttpError(400, 'invalid_record', `Invalid record at changes.${kind}[${i}]: ${err.message}`);
        }
        throw err;
      }
    }
  }
  return normalized;
}

/** Validate a register request body. Throws 400 invalid_request. */
export function validateRegisterInput(body) {
  if (!isPlainObject(body)) {
    throw new HttpError(400, 'invalid_request', 'Request body must be a JSON object');
  }
  const { username, password } = body;
  if (typeof username !== 'string' || !USERNAME_RE.test(username)) {
    throw new HttpError(
      400,
      'invalid_request',
      'username must be 3-64 characters using only letters, digits, "_", ".", or "-"',
    );
  }
  if (typeof password !== 'string' || password.length < 8 || password.length > 256) {
    throw new HttpError(400, 'invalid_request', 'password must be 8-256 characters');
  }
  return { username, password };
}

/** Validate a login request body. Throws 400 invalid_request. */
export function validateLoginInput(body) {
  if (!isPlainObject(body)) {
    throw new HttpError(400, 'invalid_request', 'Request body must be a JSON object');
  }
  const { username, password } = body;
  if (typeof username !== 'string' || typeof password !== 'string' || username.length === 0 || password.length === 0) {
    throw new HttpError(400, 'invalid_request', 'username and password are required');
  }
  return { username, password };
}
