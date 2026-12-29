import test from 'node:test';
import assert from 'node:assert/strict';
import {
  KINDS, KEY_FIELD, LIMITS, RecordError,
  parseTags, checkPagePath, checkRecord, assertRecord,
  normalizeRecord, serializeRecord, buildTombstone, fromRemote, recordKey,
} from '../src/records.js';

const NOTE = { id: 'n1', title: 'Hello', content: '# Hi\nbody', tags: ['a', 'b'], updatedAt: 1700000000000, deleted: false };
const PAGE = { path: 'concepts/my-page.md', title: 'My Page', description: 'desc', date: '2025-01-01', tags: ['t'], body: 'text', hasFrontmatter: false, topicId: 'tp1', updatedAt: 1700000000001, deleted: false };
const SOURCE = { id: 's1', filename: 'book.pdf', fileType: 'pdf', pageCount: 12, content: 'raw', annotationsText: 'ann', tags: ['r'], updatedAt: 1700000000002, deleted: false };
const TOPIC = { id: 'tp1', name: 'Topic', description: 'd', createdAt: 100, lastUsedAt: 500, updatedAt: 500, deleted: false };

test('KINDS and KEY_FIELD map every collection', () => {
  assert.deepEqual([...KINDS], ['notes', 'pages', 'sources', 'topics']);
  assert.deepEqual(KINDS.map((k) => KEY_FIELD[k]), ['id', 'path', 'id', 'id']);
});

test('serializeRecord emits the exact wire shape and drops server/local extras', () => {
  const wire = serializeRecord('notes', { ...NOTE, seq: 9, local: true, extra: 'x' });
  assert.deepEqual(wire, { id: 'n1', title: 'Hello', content: '# Hi\nbody', tags: ['a', 'b'], updatedAt: 1700000000000, deleted: false });
  assert.deepEqual(Object.keys(wire).sort(), ['content', 'deleted', 'id', 'tags', 'title', 'updatedAt']);
  assert.equal('seq' in wire, false);
  assert.equal('extra' in wire, false);
});

test('serializeRecord: page keeps protocol frontmatter fields; topicId defaults to null', () => {
  const wire = serializeRecord('pages', { ...PAGE, topicId: undefined, seq: 3 });
  assert.deepEqual(Object.keys(wire).sort(), ['body', 'date', 'deleted', 'description', 'hasFrontmatter', 'path', 'tags', 'title', 'topicId', 'updatedAt']);
  assert.equal(wire.topicId, null);
  assert.equal(wire.hasFrontmatter, false);
  assert.equal('seq' in wire, false);
  const wire2 = serializeRecord('pages', PAGE);
  assert.equal(wire2.topicId, 'tp1');
  assert.equal(wire2.date, '2025-01-01');
});

test('serializeRecord: source shape', () => {
  const wire = serializeRecord('sources', { ...SOURCE, seq: 5 });
  assert.deepEqual(wire, { id: 's1', filename: 'book.pdf', fileType: 'pdf', pageCount: 12, content: 'raw', annotationsText: 'ann', tags: ['r'], updatedAt: 1700000000002, deleted: false });
});

test('serializeRecord: topic updatedAt is derived from lastUsedAt/createdAt (protocol §5.4)', () => {
  const wire = serializeRecord('topics', { id: 'tp9', name: 'N', description: '', createdAt: 1000, lastUsedAt: 5000, updatedAt: 1000, deleted: false });
  assert.equal(wire.updatedAt, 5000);
  const wire2 = serializeRecord('topics', { id: 'tp9', name: 'N', description: '', createdAt: 7000, lastUsedAt: 5000, updatedAt: 1000, deleted: false });
  assert.equal(wire2.updatedAt, 7000);
  assert.deepEqual(Object.keys(wire).sort(), ['createdAt', 'deleted', 'description', 'id', 'lastUsedAt', 'name', 'updatedAt']);
});

test('serializeRecord rounds float updatedAt to an integer', () => {
  const wire = serializeRecord('notes', { ...NOTE, updatedAt: 1700000000000.7 });
  assert.equal(wire.updatedAt, 1700000000000);
  assert.equal(Number.isInteger(wire.updatedAt), true);
});

test('serializeRecord: tombstone serializes only key + updatedAt + deleted', () => {
  const wire = serializeRecord('notes', { id: 'n1', updatedAt: 123, deleted: true });
  assert.deepEqual(wire, { id: 'n1', updatedAt: 123, deleted: true });
  const wirePage = serializeRecord('pages', { path: 'a.md', updatedAt: 124, deleted: true });
  assert.deepEqual(wirePage, { path: 'a.md', updatedAt: 124, deleted: true });
});

test('serializeRecord throws RecordError on invalid records', () => {
  assert.throws(() => serializeRecord('notes', { ...NOTE, updatedAt: 'now' }), RecordError);
  assert.throws(() => serializeRecord('notes', { ...NOTE, deleted: 'yes' }), RecordError);
  assert.throws(() => serializeRecord('pages', { ...PAGE, path: '/leading.md' }), RecordError);
  assert.throws(() => serializeRecord('unknown-kind', NOTE), RecordError);
});

test('checkRecord accepts valid live records of every kind', () => {
  for (const [kind, rec] of [['notes', NOTE], ['pages', PAGE], ['sources', SOURCE], ['topics', TOPIC]]) {
    assert.deepEqual(checkRecord(kind, rec), { ok: true, errors: [] }, kind);
  }
});

test('checkRecord accepts minimal tombstones and rejects tombstones missing key or updatedAt', () => {
  assert.equal(checkRecord('notes', { id: 'n1', updatedAt: 5, deleted: true }).ok, true);
  assert.equal(checkRecord('pages', { path: 'a/b.md', updatedAt: 5, deleted: true }).ok, true);
  assert.equal(checkRecord('sources', { id: 's1', updatedAt: 5, deleted: true }).ok, true);
  assert.equal(checkRecord('topics', { id: 't1', updatedAt: 5, deleted: true }).ok, true);
  assert.equal(checkRecord('notes', { updatedAt: 5, deleted: true }).ok, false);
  assert.equal(checkRecord('notes', { id: 'n1', deleted: true }).ok, false);
  assert.equal(checkRecord('pages', { path: '', updatedAt: 5, deleted: true }).ok, false);
});

test('updatedAt must be a non-negative integer', () => {
  for (const bad of [-1, 1.5, '123', null, undefined, NaN, Infinity]) {
    assert.equal(checkRecord('notes', { ...NOTE, updatedAt: bad }).ok, false, String(bad));
  }
  assert.equal(checkRecord('notes', { ...NOTE, updatedAt: 0 }).ok, true);
});

test('deleted must be a boolean', () => {
  for (const bad of [1, 'false', null, undefined]) {
    assert.equal(checkRecord('notes', { ...NOTE, deleted: bad }).ok, false, String(bad));
  }
});

test('note limits: title 4096, content 8 MiB, tags 100 x 200 chars', () => {
  assert.equal(checkRecord('notes', { ...NOTE, title: 'a'.repeat(4096) }).ok, true);
  assert.equal(checkRecord('notes', { ...NOTE, title: 'a'.repeat(4097) }).ok, false);
  assert.equal(checkRecord('notes', { ...NOTE, title: 123 }).ok, false);
  assert.equal(checkRecord('notes', { ...NOTE, content: 'a'.repeat(8 * 1024 * 1024) }).ok, true);
  assert.equal(checkRecord('notes', { ...NOTE, content: 'a'.repeat(8 * 1024 * 1024 + 1) }).ok, false);
  assert.equal(checkRecord('notes', { ...NOTE, tags: Array.from({ length: 100 }, (_, i) => `t${i}`) }).ok, true);
  assert.equal(checkRecord('notes', { ...NOTE, tags: Array.from({ length: 101 }, (_, i) => `t${i}`) }).ok, false);
  assert.equal(checkRecord('notes', { ...NOTE, tags: ['a'.repeat(200)] }).ok, true);
  assert.equal(checkRecord('notes', { ...NOTE, tags: ['a'.repeat(201)] }).ok, false);
  assert.equal(checkRecord('notes', { ...NOTE, tags: 'not-array' }).ok, false);
  assert.equal(checkRecord('notes', { ...NOTE, tags: [1] }).ok, false);
});

test('page path rules: no leading slash, no .., length <= 1024', () => {
  assert.equal(checkPagePath('concepts/my-page.md'), null);
  assert.equal(typeof checkPagePath('/concepts/my-page.md'), 'string');
  assert.equal(typeof checkPagePath('concepts/../secret.md'), 'string');
  assert.equal(typeof checkPagePath('..'), 'string');
  assert.equal(checkPagePath('a'.repeat(1024)), null);
  assert.equal(typeof checkPagePath('a'.repeat(1025)), 'string');
  assert.equal(typeof checkPagePath(''), 'string');
  assert.equal(typeof checkPagePath('   '), 'string');
  assert.equal(typeof checkPagePath('a\\b.md'), 'string');
  assert.equal(typeof checkPagePath(' lead.md'), 'string');
  assert.equal(typeof checkPagePath('trail.md '), 'string');
  assert.equal(checkRecord('pages', { ...PAGE, path: '/x.md' }).ok, false);
  assert.equal(checkRecord('pages', { ...PAGE, path: 'a/../b.md' }).ok, false);
  assert.equal(checkRecord('pages', { ...PAGE, path: 'a'.repeat(1025) }).ok, false);
});

test('page limits: description 1 MiB, body 8 MiB, topicId string or null, date is a string', () => {
  assert.equal(checkRecord('pages', { ...PAGE, description: 'a'.repeat(1024 * 1024) }).ok, true);
  assert.equal(checkRecord('pages', { ...PAGE, description: 'a'.repeat(1024 * 1024 + 1) }).ok, false);
  assert.equal(checkRecord('pages', { ...PAGE, body: 'a'.repeat(8 * 1024 * 1024 + 1) }).ok, false);
  assert.equal(checkRecord('pages', { ...PAGE, topicId: 42 }).ok, false);
  assert.equal(checkRecord('pages', { ...PAGE, topicId: null }).ok, true);
  assert.equal(checkRecord('pages', { ...PAGE, date: 20250101 }).ok, false);
  assert.equal(checkRecord('pages', { ...PAGE, hasFrontmatter: 'yes' }).ok, false);
});

test('source limits: content 16 MiB, annotationsText 1 MiB, fileType string, pageCount non-negative int', () => {
  assert.equal(checkRecord('sources', { ...SOURCE, content: 'a'.repeat(16 * 1024 * 1024) }).ok, true);
  assert.equal(checkRecord('sources', { ...SOURCE, content: 'a'.repeat(16 * 1024 * 1024 + 1) }).ok, false);
  assert.equal(checkRecord('sources', { ...SOURCE, annotationsText: 'a'.repeat(1024 * 1024 + 1) }).ok, false);
  assert.equal(checkRecord('sources', { ...SOURCE, pageCount: -1 }).ok, false);
  assert.equal(checkRecord('sources', { ...SOURCE, pageCount: 1.5 }).ok, false);
  assert.equal(checkRecord('sources', { ...SOURCE, pageCount: '12' }).ok, false);
  assert.equal(checkRecord('sources', { ...SOURCE, fileType: 5 }).ok, false);
  assert.equal(checkRecord('sources', { ...SOURCE, filename: 5 }).ok, false);
});

test('topic validation: name required, createdAt/lastUsedAt non-negative ints', () => {
  assert.equal(checkRecord('topics', TOPIC).ok, true);
  assert.equal(checkRecord('topics', { ...TOPIC, name: 123 }).ok, false);
  assert.equal(checkRecord('topics', { ...TOPIC, createdAt: -5 }).ok, false);
  assert.equal(checkRecord('topics', { ...TOPIC, lastUsedAt: 'x' }).ok, false);
  assert.equal(checkRecord('topics', { ...TOPIC, deleted: true, name: undefined }).ok, true);
});

test('assertRecord throws RecordError with the collected errors', () => {
  assert.throws(() => assertRecord('notes', { ...NOTE, title: 5 }), (e) => e instanceof RecordError && e.message.length > 0);
});

test('recordKey extracts the key field of each kind', () => {
  assert.equal(recordKey('notes', NOTE), 'n1');
  assert.equal(recordKey('pages', PAGE), 'concepts/my-page.md');
  assert.equal(recordKey('sources', SOURCE), 's1');
  assert.equal(recordKey('topics', TOPIC), 'tp1');
  assert.equal(recordKey('notes', {}), undefined);
});

test('parseTags splits on commas, Chinese commas, semicolons and #, trimming and deduping', () => {
  assert.deepEqual(parseTags('ml, attention #paper'), ['ml', 'attention', 'paper']);
  assert.deepEqual(parseTags('#a #b#c'), ['a', 'b', 'c']);
  assert.deepEqual(parseTags('阅读，笔记、  ml ；AI'), ['阅读', '笔记', 'ml', 'AI']);
  assert.deepEqual(parseTags('a, a, A'), ['a', 'A']);
  assert.deepEqual(parseTags(['x', ' y ', '', 'x']), ['x', 'y']);
  assert.deepEqual(parseTags(''), []);
  assert.deepEqual(parseTags(undefined), []);
  assert.deepEqual(parseTags(null), []);
  assert.deepEqual(parseTags(123), ['123']);
});

test('normalizeRecord fills defaults for live records and keeps tombstones minimal', () => {
  const note = normalizeRecord('notes', { id: 'n9', updatedAt: 10 });
  assert.deepEqual(note, { id: 'n9', title: '', content: '', tags: [], updatedAt: 10, deleted: false });
  const page = normalizeRecord('pages', { path: 'concepts/a.md', updatedAt: 11 });
  assert.deepEqual(page, { path: 'concepts/a.md', title: '', description: '', date: '', tags: [], body: '', hasFrontmatter: false, topicId: null, updatedAt: 11, deleted: false });
  const source = normalizeRecord('sources', { id: 's9', filename: 'a.pdf', updatedAt: 12 });
  assert.equal(source.fileType, '');
  assert.equal(source.pageCount, 0);
  assert.equal(source.content, '');
  assert.equal(source.annotationsText, '');
  const topic = normalizeRecord('topics', { id: 't9', name: 'T', updatedAt: 13 });
  assert.equal(topic.createdAt, 0);
  assert.equal(topic.lastUsedAt, 0);
  const tomb = normalizeRecord('notes', { id: 'n9', updatedAt: 14, deleted: true });
  assert.deepEqual(tomb, { id: 'n9', updatedAt: 14, deleted: true });
});

test('fromRemote strips seq and yields the stored shape', () => {
  const stored = fromRemote('notes', { ...NOTE, seq: 77 });
  assert.deepEqual(stored, NOTE);
  assert.equal('seq' in stored, false);
});

test('buildTombstone builds a minimal tombstone', () => {
  assert.deepEqual(buildTombstone('notes', 'n1', 100), { id: 'n1', updatedAt: 100, deleted: true });
  assert.deepEqual(buildTombstone('pages', 'a/b.md', 101), { path: 'a/b.md', updatedAt: 101, deleted: true });
});

test('LIMITS are the protocol numbers', () => {
  assert.equal(LIMITS.noteTitle, 4096);
  assert.equal(LIMITS.noteContent, 8 * 1024 * 1024);
  assert.equal(LIMITS.pageBody, 8 * 1024 * 1024);
  assert.equal(LIMITS.sourceContent, 16 * 1024 * 1024);
  assert.equal(LIMITS.description, 1024 * 1024);
  assert.equal(LIMITS.annotationsText, 1024 * 1024);
  assert.equal(LIMITS.tagsCount, 100);
  assert.equal(LIMITS.tagLength, 200);
  assert.equal(LIMITS.pagePath, 1024);
});
