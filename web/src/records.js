// Pure record validation / serialization for the Plume Cloud Sync Protocol v1
// (docs/cloud-sync-protocol.md §2 and §7). No DOM APIs: runs in Node tests.

export const KINDS = ['notes', 'pages', 'sources', 'topics'];
export const KEY_FIELD = { notes: 'id', pages: 'path', sources: 'id', topics: 'id' };

export const LIMITS = {
  noteTitle: 4096,
  noteContent: 8 * 1024 * 1024,
  pageBody: 8 * 1024 * 1024,
  sourceContent: 16 * 1024 * 1024,
  tagsCount: 100,
  tagLength: 200,
  pagePath: 1024,
  description: 1024 * 1024,
  annotationsText: 1024 * 1024,
};

export class RecordError extends Error {
  constructor(message, kind) {
    super(message);
    this.name = 'RecordError';
    this.kind = kind;
  }
}

const encoder = typeof TextEncoder !== 'undefined' ? new TextEncoder() : null;

function byteLength(str) {
  if (encoder) return encoder.encode(str).length;
  return unescape(encodeURIComponent(str)).length;
}

export function isPlainObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

/** Parse a free-form tag input ("a, b #c") into a clean array of tag strings. */
export function parseTags(input) {
  const tokens = Array.isArray(input) ? input : String(input ?? '').split(/[,，、;；#]+/);
  const out = [];
  for (const token of tokens) {
    const tag = String(token).trim().replace(/^#+/, '').trim();
    if (tag && !out.includes(tag)) out.push(tag);
  }
  return out;
}

/** Page paths must be relative (no leading "/") and must not contain "..". */
export function checkPagePath(path) {
  if (typeof path !== 'string') return '页面路径必须是字符串';
  const trimmed = path.trim();
  if (!trimmed) return '页面路径不能为空';
  if (trimmed !== path) return '页面路径首尾不能有空白';
  if (byteLength(path) > LIMITS.pagePath) return `页面路径不能超过 ${LIMITS.pagePath} 字节`;
  if (path.startsWith('/')) return '页面路径不能以 / 开头';
  if (path.includes('..')) return '页面路径不能包含 ..';
  if (path.includes('\\')) return '页面路径请使用 / 作为分隔符';
  return null;
}

export function recordKey(kind, record) {
  const field = KEY_FIELD[kind];
  if (!field) throw new RecordError(`unknown record kind: ${kind}`, kind);
  return record ? record[field] : undefined;
}

function checkKey(errors, kind, value) {
  const field = KEY_FIELD[kind];
  if (kind === 'pages') {
    const problem = checkPagePath(value);
    if (problem) errors.push(`pages.${field}: ${problem}`);
    return;
  }
  if (typeof value !== 'string' || value.length === 0) errors.push(`${kind}.${field} must be a non-empty string`);
  else if (value.length > 512) errors.push(`${kind}.${field} is too long`);
}

function checkString(errors, label, value, { max, optional = false } = {}) {
  if (value === undefined) {
    if (!optional) errors.push(`${label} must be a string`);
    return;
  }
  if (typeof value !== 'string') {
    errors.push(`${label} must be a string`);
    return;
  }
  if (max !== undefined && byteLength(value) > max) errors.push(`${label} exceeds ${max} bytes`);
}

function checkTags(errors, label, tags) {
  if (!Array.isArray(tags)) {
    errors.push(`${label} must be an array of strings`);
    return;
  }
  if (tags.length > LIMITS.tagsCount) errors.push(`${label} exceeds ${LIMITS.tagsCount} entries`);
  tags.forEach((tag, i) => {
    if (typeof tag !== 'string') errors.push(`${label}[${i}] must be a string`);
    else if (tag.length > LIMITS.tagLength) errors.push(`${label}[${i}] exceeds ${LIMITS.tagLength} chars`);
  });
}

function checkNonNegInt(errors, label, value, { optional = false } = {}) {
  if (value === undefined) {
    if (!optional) errors.push(`${label} must be a non-negative integer`);
    return;
  }
  if (!Number.isInteger(value) || value < 0) errors.push(`${label} must be a non-negative integer`);
}

function validateFields(kind, rec, errors) {
  switch (kind) {
    case 'notes':
      checkString(errors, 'note.title', rec.title, { max: LIMITS.noteTitle });
      checkString(errors, 'note.content', rec.content, { max: LIMITS.noteContent });
      checkTags(errors, 'note.tags', rec.tags);
      break;
    case 'pages':
      checkString(errors, 'page.title', rec.title);
      checkString(errors, 'page.description', rec.description, { max: LIMITS.description });
      checkString(errors, 'page.date', rec.date);
      checkTags(errors, 'page.tags', rec.tags);
      checkString(errors, 'page.body', rec.body, { max: LIMITS.pageBody });
      if (typeof rec.hasFrontmatter !== 'boolean') errors.push('page.hasFrontmatter must be a boolean');
      if (rec.topicId !== null && (typeof rec.topicId !== 'string' || rec.topicId.length === 0)) {
        errors.push('page.topicId must be a non-empty string or null');
      }
      break;
    case 'sources':
      checkString(errors, 'source.filename', rec.filename);
      checkString(errors, 'source.fileType', rec.fileType);
      checkNonNegInt(errors, 'source.pageCount', rec.pageCount);
      checkString(errors, 'source.content', rec.content, { max: LIMITS.sourceContent });
      checkString(errors, 'source.annotationsText', rec.annotationsText, { max: LIMITS.annotationsText });
      checkTags(errors, 'source.tags', rec.tags);
      break;
    case 'topics':
      checkString(errors, 'topic.name', rec.name);
      checkString(errors, 'topic.description', rec.description);
      checkNonNegInt(errors, 'topic.createdAt', rec.createdAt);
      checkNonNegInt(errors, 'topic.lastUsedAt', rec.lastUsedAt);
      break;
    default:
      errors.push(`unknown record kind: ${kind}`);
  }
}

/**
 * Validate a record against the protocol's record shape and §7 limits.
 * Returns { ok, errors }. Tombstones (deleted: true) may omit non-key fields.
 */
export function checkRecord(kind, rec) {
  const errors = [];
  if (!KINDS.includes(kind)) return { ok: false, errors: [`unknown record kind: ${kind}`] };
  if (!isPlainObject(rec)) return { ok: false, errors: ['record must be an object'] };
  checkKey(errors, kind, rec[KEY_FIELD[kind]]);
  if (typeof rec.deleted !== 'boolean') errors.push(`${kind}.deleted must be a boolean`);
  checkNonNegInt(errors, `${kind}.updatedAt`, rec.updatedAt);
  if (rec.deleted !== true) validateFields(kind, rec, errors);
  return { ok: errors.length === 0, errors };
}

export function assertRecord(kind, rec) {
  const { ok, errors } = checkRecord(kind, rec);
  if (!ok) throw new RecordError(errors[0], kind);
  return rec;
}

/** Fill defaults for a record so callers may pass partial objects. */
export function normalizeRecord(kind, raw) {
  if (!KINDS.includes(kind)) throw new RecordError(`unknown record kind: ${kind}`, kind);
  if (!isPlainObject(raw)) throw new RecordError('record must be an object', kind);
  const keyValue = raw[KEY_FIELD[kind]];
  const deleted = raw.deleted === undefined ? false : raw.deleted;
  const out = { [KEY_FIELD[kind]]: keyValue, updatedAt: raw.updatedAt, deleted };
  if (deleted === true) return out;
  switch (kind) {
    case 'notes':
      return {
        id: keyValue,
        title: raw.title === undefined ? '' : raw.title,
        content: raw.content === undefined ? '' : raw.content,
        tags: raw.tags === undefined ? [] : raw.tags,
        updatedAt: raw.updatedAt,
        deleted,
      };
    case 'pages':
      return {
        path: keyValue,
        title: raw.title === undefined ? '' : raw.title,
        description: raw.description === undefined ? '' : raw.description,
        date: raw.date === undefined ? '' : raw.date,
        tags: raw.tags === undefined ? [] : raw.tags,
        body: raw.body === undefined ? '' : raw.body,
        hasFrontmatter: raw.hasFrontmatter === undefined ? false : raw.hasFrontmatter,
        topicId: raw.topicId === undefined ? null : raw.topicId,
        updatedAt: raw.updatedAt,
        deleted,
      };
    case 'sources':
      return {
        id: keyValue,
        filename: raw.filename === undefined ? '' : raw.filename,
        fileType: raw.fileType === undefined ? '' : raw.fileType,
        pageCount: raw.pageCount === undefined ? 0 : raw.pageCount,
        content: raw.content === undefined ? '' : raw.content,
        annotationsText: raw.annotationsText === undefined ? '' : raw.annotationsText,
        tags: raw.tags === undefined ? [] : raw.tags,
        updatedAt: raw.updatedAt,
        deleted,
      };
    case 'topics':
      return {
        id: keyValue,
        name: raw.name === undefined ? '' : raw.name,
        description: raw.description === undefined ? '' : raw.description,
        createdAt: raw.createdAt === undefined ? 0 : raw.createdAt,
        lastUsedAt: raw.lastUsedAt === undefined ? 0 : raw.lastUsedAt,
        updatedAt: raw.updatedAt,
        deleted,
      };
    default:
      throw new RecordError(`unknown record kind: ${kind}`, kind);
  }
}

/**
 * Produce the exact wire shape for a push payload (known fields only —
 * `seq` and any client-local metadata are dropped) and validate it.
 */
export function serializeRecord(kind, raw) {
  // Round updatedAt to an integer if it is a numeric float (e.g. performance.now based clocks).
  const input = isPlainObject(raw) && typeof raw.updatedAt === 'number' && !Number.isInteger(raw.updatedAt)
    ? { ...raw, updatedAt: Math.max(0, Math.floor(raw.updatedAt)) }
    : raw;
  const rec = normalizeRecord(kind, input);
  if (kind === 'topics' && rec.deleted !== true) {
    // updatedAt for a topic is a sync-only field derived as max(lastUsedAt, createdAt).
    const derived = Math.max(
      Number.isFinite(rec.updatedAt) ? rec.updatedAt : 0,
      Number.isFinite(rec.lastUsedAt) ? rec.lastUsedAt : 0,
      Number.isFinite(rec.createdAt) ? rec.createdAt : 0,
      Number.isInteger(rec.updatedAt) && rec.updatedAt >= 0 ? rec.updatedAt : 0
    );
    if (Number.isInteger(derived)) rec.updatedAt = derived;
  }
  return assertRecord(kind, rec);
}

/** Serialize a dirty-map entry as a push record (live record or tombstone). */
export function buildTombstone(kind, key, updatedAt) {
  return assertRecord(kind, { [KEY_FIELD[kind]]: key, updatedAt, deleted: true });
}

/** Normalize a record received from the server (drops `seq` and unknown fields). */
export function fromRemote(kind, raw) {
  return normalizeRecord(kind, raw);
}
