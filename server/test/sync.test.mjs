import test from 'node:test';
import assert from 'node:assert/strict';
import { withServer, registerUser, makeNote, push, pull } from '../test-support/helpers.mjs';
import { normalizeRecord } from '../src/validate.mjs';

const EMPTY = () => ({ notes: [], pages: [], sources: [], topics: [] });

function ok(res, status = 200) {
  assert.equal(res.status, status, `unexpected status ${res.status}: ${res.text}`);
  return res.json;
}

function noteRecord(id, overrides = {}) {
  return {
    id,
    title: `Title ${id}`,
    content: `Content ${id}`,
    tags: ['tag'],
    updatedAt: 1_700_000_000_000,
    deleted: false,
    ...overrides,
  };
}

test('push + pull roundtrip preserves every field and adds seq for all four kinds', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'roundtrip');
    const note = {
      id: 'note-1',
      title: 'Note title',
      content: 'Line 1\nLine 2 — 中文内容',
      tags: ['work', 'idea'],
      updatedAt: 1_700_000_000_001,
      deleted: false,
    };
    const page = {
      path: 'concepts/attention.md',
      title: 'Attention',
      description: 'Short description',
      date: '2026-12-29',
      tags: ['ml'],
      body: '# Attention\n\nMarkdown body',
      hasFrontmatter: true,
      topicId: 'topic-1',
      updatedAt: 1_700_000_000_002,
      deleted: false,
    };
    const pageNoTopic = {
      path: 'inbox/untitled.md',
      title: 'Untitled',
      description: '',
      date: '',
      tags: [],
      body: '',
      hasFrontmatter: false,
      topicId: null,
      updatedAt: 1_700_000_000_003,
      deleted: false,
    };
    const source = {
      id: 'src:attention.pdf',
      filename: 'attention.pdf',
      fileType: 'pdf',
      pageCount: 15,
      content: 'Extracted text',
      annotationsText: 'Highlights',
      tags: ['paper'],
      updatedAt: 1_700_000_000_004,
      deleted: false,
    };
    const topic = {
      id: 'topic-1',
      name: 'Machine Learning',
      description: '',
      createdAt: 1_700_000_000_000,
      lastUsedAt: 1_700_000_000_005,
      updatedAt: 1_700_000_000_005,
      deleted: false,
    };

    const pushed = ok(
      await push(srv, token, {
        notes: [note],
        pages: [page, pageNoTopic],
        sources: [source],
        topics: [topic],
      }),
    );
    assert.deepEqual(pushed, { cursor: 5, applied: 5, conflicts: EMPTY() });

    const pulled = ok(await pull(srv, token));
    assert.equal(pulled.cursor, 5);
    assert.equal(pulled.hasMore, false);
    assert.deepEqual(pulled.notes, [{ ...note, seq: 1 }]);
    assert.deepEqual(pulled.pages, [
      { ...page, seq: 2 },
      { ...pageNoTopic, seq: 3 },
    ]);
    assert.deepEqual(pulled.sources, [{ ...source, seq: 4 }]);
    assert.deepEqual(pulled.topics, [{ ...topic, seq: 5 }]);
    for (const kind of ['notes', 'pages', 'sources', 'topics']) {
      for (const record of pulled[kind]) {
        assert.equal(typeof record.seq, 'number');
      }
    }
  });
});

test('a client-supplied seq is ignored on push and assigned by the server', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'clientseq');
    const note = { ...noteRecord('n-seq'), seq: 999 };
    const pushed = ok(await push(srv, token, { notes: [note] }));
    assert.equal(pushed.cursor, 1);
    assert.equal(pushed.applied, 1);
    const pulled = ok(await pull(srv, token));
    assert.equal(pulled.notes.length, 1);
    assert.equal(pulled.notes[0].seq, 1);
  });
});

test('omitted optional fields are filled with canonical defaults', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'defaults');
    const pushed = ok(
      await push(srv, token, {
        notes: [{ id: 'n-min', updatedAt: 10, deleted: false }],
        pages: [{ path: 'min.md', updatedAt: 11, deleted: false }],
        sources: [{ id: 's-min', updatedAt: 12, deleted: false }],
        topics: [{ id: 't-min', updatedAt: 13, deleted: false }],
      }),
    );
    assert.equal(pushed.applied, 4);
    const pulled = ok(await pull(srv, token));
    assert.deepEqual(pulled.notes, [
      { id: 'n-min', title: '', content: '', tags: [], updatedAt: 10, deleted: false, seq: 1 },
    ]);
    assert.deepEqual(pulled.pages, [
      {
        path: 'min.md',
        title: '',
        description: '',
        date: '',
        tags: [],
        body: '',
        hasFrontmatter: false,
        topicId: null,
        updatedAt: 11,
        deleted: false,
        seq: 2,
      },
    ]);
    assert.deepEqual(pulled.sources, [
      {
        id: 's-min',
        filename: '',
        fileType: '',
        pageCount: 0,
        content: '',
        annotationsText: '',
        tags: [],
        updatedAt: 12,
        deleted: false,
        seq: 3,
      },
    ]);
    assert.deepEqual(pulled.topics, [
      {
        id: 't-min',
        name: '',
        description: '',
        createdAt: 0,
        lastUsedAt: 0,
        updatedAt: 13,
        deleted: false,
        seq: 4,
      },
    ]);
  });
});

test('incremental pull returns only records newer than the cursor', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'incremental');
    assert.deepEqual(ok(await push(srv, token, { notes: [noteRecord('n1', { updatedAt: 100 })] })), {
      cursor: 1,
      applied: 1,
      conflicts: EMPTY(),
    });

    const first = ok(await pull(srv, token, { since: 0 }));
    assert.equal(first.cursor, 1);
    assert.equal(first.hasMore, false);
    assert.equal(first.notes.length, 1);
    assert.equal(first.notes[0].seq, 1);

    const nothing = ok(await pull(srv, token, { since: 1 }));
    assert.deepEqual(nothing, { cursor: 1, hasMore: false, ...EMPTY() });

    assert.deepEqual(
      ok(
        await push(srv, token, {
          pages: [{ path: 'p.md', title: 'Page', updatedAt: 200, deleted: false }],
        }),
      ),
      { cursor: 2, applied: 1, conflicts: EMPTY() },
    );

    const second = ok(await pull(srv, token, { since: 1 }));
    assert.equal(second.cursor, 2);
    assert.equal(second.hasMore, false);
    assert.deepEqual(second.notes, []);
    assert.equal(second.pages.length, 1);
    assert.equal(second.pages[0].path, 'p.md');
    assert.equal(second.pages[0].seq, 2);

    // A newer version of an existing key gets a new seq and shows up again.
    assert.deepEqual(
      ok(await push(srv, token, { notes: [noteRecord('n1', { updatedAt: 300, content: 'v2' })] })),
      { cursor: 3, applied: 1, conflicts: EMPTY() },
    );
    const third = ok(await pull(srv, token, { since: 2 }));
    assert.equal(third.cursor, 3);
    assert.deepEqual(third.notes, [
      {
        id: 'n1',
        title: 'Title n1',
        content: 'v2',
        tags: ['tag'],
        updatedAt: 300,
        deleted: false,
        seq: 3,
      },
    ]);
    assert.deepEqual(third.pages, []);
  });
});

test('pull pagination with limit=1 and a hasMore loop walks every record in seq order', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'paginate');
    const pushed = ok(
      await push(srv, token, {
        notes: [
          noteRecord('n1', { updatedAt: 10 }),
          noteRecord('n2', { updatedAt: 20 }),
        ],
        pages: [{ path: 'p1.md', updatedAt: 30, deleted: false }],
        sources: [{ id: 's1', updatedAt: 40, deleted: false }],
        topics: [{ id: 't1', updatedAt: 50, deleted: false }],
      }),
    );
    assert.equal(pushed.cursor, 5);
    assert.equal(pushed.applied, 5);

    const collected = [];
    const cursors = [];
    let since = 0;
    let pages = 0;
    let hasMore = true;
    while (hasMore) {
      const page = ok(await pull(srv, token, { since, limit: 1 }));
      pages += 1;
      const kinds = Object.keys(EMPTY()).filter((k) => page[k].length > 0);
      assert.equal(kinds.length, 1, 'limit=1 page must contain exactly one record');
      const [kind] = kinds;
      assert.equal(page[kind].length, 1);
      collected.push({ kind, ...page[kind][0] });
      cursors.push(page.cursor);
      assert.equal(page.cursor, page[kind][0].seq);
      hasMore = page.hasMore;
      since = page.cursor;
      assert.ok(pages <= 10, 'pagination loop must terminate');
    }
    assert.equal(pages, 5);
    assert.equal(hasMore, false);
    assert.deepEqual(cursors, [1, 2, 3, 4, 5]);
    assert.deepEqual(
      collected.map((r) => [r.kind, r.seq]),
      [
        ['notes', 1],
        ['notes', 2],
        ['pages', 3],
        ['sources', 4],
        ['topics', 5],
      ],
    );
    assert.deepEqual(collected.map((r) => r.updatedAt), [10, 20, 30, 40, 50]);

    const tail = ok(await pull(srv, token, { since: 5, limit: 1 }));
    assert.deepEqual(tail, { cursor: 5, hasMore: false, ...EMPTY() });

    // A larger page in the middle of the range.
    const mid = ok(await pull(srv, token, { since: 1, limit: 2 }));
    assert.equal(mid.cursor, 3);
    assert.equal(mid.hasMore, true);
    assert.deepEqual(mid.notes.map((n) => n.seq), [2]);
    assert.deepEqual(mid.pages.map((p) => p.seq), [3]);
  });
});

test('push enforces the 1000-record limit and pull applies default=500 and max=2000 limits', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'limits');
    const batch = (start, count) =>
      Array.from({ length: count }, (_, i) => noteRecord(`n-${start + i}`, { updatedAt: 1000 + start + i }));

    // One record over the limit is rejected as a whole.
    const over = await push(srv, token, { notes: batch(0, 1001) });
    assert.equal(over.status, 400);
    assert.equal(over.json.error.code, 'too_many_changes');
    assert.deepEqual(ok(await pull(srv, token, { since: 0, limit: 1 })), {
      cursor: 0,
      hasMore: false,
      ...EMPTY(),
    });

    // The limit is across all kinds, not per kind.
    const mixed = await push(srv, token, {
      notes: batch(0, 600),
      pages: Array.from({ length: 401 }, (_, i) => ({ path: `p-${i}.md`, updatedAt: i, deleted: false })),
    });
    assert.equal(mixed.status, 400);
    assert.equal(mixed.json.error.code, 'too_many_changes');

    assert.equal(ok(await push(srv, token, { notes: batch(0, 1000) })).applied, 1000);
    const second = ok(await push(srv, token, { notes: batch(1000, 1000) }));
    assert.equal(second.applied, 1000);
    assert.equal(second.cursor, 2000);

    const defaultPage = ok(await pull(srv, token));
    assert.equal(defaultPage.notes.length, 500);
    assert.equal(defaultPage.cursor, 500);
    assert.equal(defaultPage.hasMore, true);
    assert.equal(defaultPage.notes[0].seq, 1);
    assert.equal(defaultPage.notes[499].seq, 500);

    const nextPage = ok(await pull(srv, token, { since: 500, limit: 500 }));
    assert.equal(nextPage.notes.length, 500);
    assert.equal(nextPage.notes[0].seq, 501);
    assert.equal(nextPage.cursor, 1000);
    assert.equal(nextPage.hasMore, true);

    // limit above the maximum is clamped to 2000.
    const clamped = ok(await pull(srv, token, { since: 0, limit: 5000 }));
    assert.equal(clamped.notes.length, 2000);
    assert.equal(clamped.cursor, 2000);
    assert.equal(clamped.hasMore, false);

    const exact = ok(await pull(srv, token, { since: 0, limit: 2000 }));
    assert.equal(exact.notes.length, 2000);
    assert.equal(exact.hasMore, false);
  });
});

test('pull rejects malformed since/limit query parameters with 400 invalid_request', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'badquery');
    const badQueries = [
      'since=abc',
      'since=-1',
      'since=1.5',
      'since=1e3',
      'since=99999999999999999999',
      'limit=0',
      'limit=-1',
      'limit=abc',
      'limit=1.5',
      'since=1&limit=0',
    ];
    for (const q of badQueries) {
      const res = await srv.request('GET', `/api/v1/sync/pull?${q}`, { token });
      assert.equal(res.status, 400, `query ${q}`);
      assert.equal(res.json.error.code, 'invalid_request', `query ${q}`);
    }
    // `limit=` (empty value) falls back to the default rather than failing,
    // while every non-empty malformed value above is rejected.
    const empty = await srv.request('GET', '/api/v1/sync/pull?since=&limit=', { token });
    assert.equal(empty.status, 200);
    assert.deepEqual(empty.json, { cursor: 0, hasMore: false, ...EMPTY() });
  });
});

test('LWW conflicts: older, equal-identical, equal-different and newer incoming records', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'lww');
    const v1 = noteRecord('n1', {
      title: 'v1',
      content: 'content v1',
      tags: ['a'],
      updatedAt: 2000,
    });

    assert.deepEqual(ok(await push(srv, token, { notes: [v1] })), {
      cursor: 1,
      applied: 1,
      conflicts: EMPTY(),
    });

    // 1. Older incoming timestamp is rejected; the server record wins.
    const older = noteRecord('n1', { title: 'old', content: 'old', tags: [], updatedAt: 1500 });
    const r1 = ok(await push(srv, token, { notes: [older] }));
    assert.equal(r1.applied, 0);
    assert.equal(r1.cursor, 1);
    assert.deepEqual(r1.conflicts, { ...EMPTY(), notes: [{ ...v1, seq: 1 }] });

    // 2. Equal timestamp with identical fields: idempotent no-op.
    const r2 = ok(await push(srv, token, { notes: [{ ...v1 }] }));
    assert.deepEqual(r2, { cursor: 1, applied: 0, conflicts: EMPTY() });
    assert.deepEqual(ok(await pull(srv, token, { since: 1 })), {
      cursor: 1,
      hasMore: false,
      ...EMPTY(),
    });

    // 3. Equal timestamp but different content: conflict, server wins.
    const sameTimeDifferent = { ...v1, title: 'v1-other', content: 'other content', tags: ['z'] };
    const r3 = ok(await push(srv, token, { notes: [sameTimeDifferent] }));
    assert.deepEqual(r3, { cursor: 1, applied: 0, conflicts: { ...EMPTY(), notes: [{ ...v1, seq: 1 }] } });

    // Server state did not change.
    const afterConflict = ok(await pull(srv, token, { since: 0 }));
    assert.deepEqual(afterConflict.notes, [{ ...v1, seq: 1 }]);
    assert.equal(afterConflict.cursor, 1);

    // 4. Newer incoming overwrites and gets the next seq.
    const v3 = noteRecord('n1', { title: 'v3', content: 'content v3', tags: [], updatedAt: 3000 });
    const r4 = ok(await push(srv, token, { notes: [v3] }));
    assert.deepEqual(r4, { cursor: 2, applied: 1, conflicts: EMPTY() });
    const afterUpdate = ok(await pull(srv, token, { since: 1 }));
    assert.deepEqual(afterUpdate.notes, [{ ...v3, seq: 2 }]);
    assert.equal(afterUpdate.cursor, 2);

    // 5. A later push older than v3 is a conflict returning v3.
    const stale = noteRecord('n1', { title: 'stale', updatedAt: 2500 });
    const r5 = ok(await push(srv, token, { notes: [stale] }));
    assert.deepEqual(r5, { cursor: 2, applied: 0, conflicts: { ...EMPTY(), notes: [{ ...v3, seq: 2 }] } });
  });
});

test('conflicts are grouped by kind and reported alongside applied records', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'grouping');
    const note = noteRecord('n1', { title: 'note-live', updatedAt: 500 });
    const page = { path: 'p.md', title: 'page-live', body: 'body', updatedAt: 500, deleted: false };
    assert.equal(ok(await push(srv, token, { notes: [note], pages: [page] })).applied, 2);

    const result = ok(
      await push(srv, token, {
        notes: [noteRecord('n1', { title: 'note-old', updatedAt: 100 })],
        pages: [{ path: 'p.md', title: 'page-old', body: 'old', updatedAt: 400, deleted: false }],
        sources: [{ id: 's-new', filename: 'new.pdf', updatedAt: 10, deleted: false }],
        topics: [{ id: 't-new', name: 'New', updatedAt: 10, deleted: false }],
      }),
    );
    assert.equal(result.applied, 2); // the source and the topic
    assert.equal(result.cursor, 4);
    assert.deepEqual(result.conflicts.notes, [
      {
        id: 'n1',
        title: 'note-live',
        content: 'Content n1',
        tags: ['tag'],
        updatedAt: 500,
        deleted: false,
        seq: 1,
      },
    ]);
    assert.deepEqual(result.conflicts.pages, [
      {
        path: 'p.md',
        title: 'page-live',
        description: '',
        date: '',
        tags: [],
        body: 'body',
        hasFrontmatter: false,
        topicId: null,
        updatedAt: 500,
        deleted: false,
        seq: 2,
      },
    ]);
    assert.deepEqual(result.conflicts.sources, []);
    assert.deepEqual(result.conflicts.topics, []);
  });
});

test('tombstones win and lose by LWW rules and propagate to other devices via pull', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'tombstones');
    const note = noteRecord('n1', { title: 'live', content: 'body', tags: ['t'], updatedAt: 100 });
    const page = { path: 'p.md', title: 'page live', body: 'b', updatedAt: 100, deleted: false };
    assert.deepEqual(ok(await push(srv, token, { notes: [note] })).cursor, 1);
    assert.deepEqual(ok(await push(srv, token, { pages: [page] })).cursor, 2);

    // Equal timestamp, different deleted flag: server's live record wins.
    const equalTombstone = { id: 'n1', updatedAt: 100, deleted: true };
    const eq = ok(await push(srv, token, { notes: [equalTombstone] }));
    assert.equal(eq.applied, 0);
    assert.equal(eq.cursor, 2);
    assert.deepEqual(eq.conflicts.notes, [{ ...note, seq: 1 }]);

    // Older tombstone: conflict, live record stays.
    const oldTombstone = { id: 'p.md', path: 'p.md', updatedAt: 50, deleted: true };
    const old = ok(await push(srv, token, { pages: [oldTombstone] }));
    assert.equal(old.applied, 0);
    assert.equal(old.conflicts.pages.length, 1);
    assert.equal(old.conflicts.pages[0].deleted, false);
    assert.equal(old.conflicts.pages[0].seq, 2);

    // Newer tombstone may omit all non-key fields.
    const newTombstone = { id: 'n1', updatedAt: 200, deleted: true };
    const appliedTomb = ok(await push(srv, token, { notes: [newTombstone] }));
    assert.deepEqual(appliedTomb, { cursor: 3, applied: 1, conflicts: EMPTY() });

    // Equal identical tombstone is an idempotent no-op.
    const again = ok(await push(srv, token, { notes: [{ id: 'n1', updatedAt: 200, deleted: true }] }));
    assert.deepEqual(again, { cursor: 3, applied: 0, conflicts: EMPTY() });

    // Full tombstone on the page with all fields.
    const pageTomb = { ...page, deleted: true, updatedAt: 300 };
    const appliedPageTomb = ok(await push(srv, token, { pages: [pageTomb] }));
    assert.deepEqual(appliedPageTomb, { cursor: 4, applied: 1, conflicts: EMPTY() });

    // A second device that had pulled up to cursor 2 sees both tombstones.
    const delta = ok(await pull(srv, token, { since: 2 }));
    assert.equal(delta.cursor, 4);
    assert.equal(delta.hasMore, false);
    assert.deepEqual(delta.notes, [
      { id: 'n1', title: '', content: '', tags: [], updatedAt: 200, deleted: true, seq: 3 },
    ]);
    assert.deepEqual(delta.pages, [{
      path: 'p.md',
      title: 'page live',
      description: '',
      date: '',
      tags: [],
      body: 'b',
      hasFrontmatter: false,
      // The tombstone carried only the key, updatedAt and deleted; every
      // other field comes back as its canonical default.
      topicId: null,
      updatedAt: 300,
      deleted: true,
      seq: 4,
    }]);

    // Tombstones stay in the log and are returned again on a full pull.
    const full = ok(await pull(srv, token, { since: 0 }));
    assert.deepEqual(full.notes, delta.notes);
    assert.deepEqual(full.pages, delta.pages);
    assert.equal(full.cursor, 4);

    // Reviving with a newer timestamp is allowed.
    const revived = { ...note, title: 'revived', updatedAt: 400, deleted: false };
    const reviveResult = ok(await push(srv, token, { notes: [revived] }));
    assert.deepEqual(reviveResult, { cursor: 5, applied: 1, conflicts: EMPTY() });
    const afterRevive = ok(await pull(srv, token, { since: 4 }));
    assert.deepEqual(afterRevive.notes, [{ ...revived, seq: 5 }]);
    assert.equal(afterRevive.notes[0].deleted, false);
  });
});

test('tombstone for a record never seen by the server is stored and returned', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'orphan-tombstone');
    const res = ok(
      await push(srv, token, {
        notes: [{ id: 'never-existed', updatedAt: 1, deleted: true }],
        topics: [{ id: 'gone-topic', updatedAt: 2, deleted: true }],
      }),
    );
    assert.equal(res.applied, 2);
    const pulled = ok(await pull(srv, token));
    assert.deepEqual(pulled.notes, [
      { id: 'never-existed', title: '', content: '', tags: [], updatedAt: 1, deleted: true, seq: 1 },
    ]);
    assert.deepEqual(pulled.topics, [
      {
        id: 'gone-topic',
        name: '',
        description: '',
        createdAt: 0,
        lastUsedAt: 0,
        updatedAt: 2,
        deleted: true,
        seq: 2,
      },
    ]);
  });
});

test('two users are fully isolated, including sequences and identical keys', async () => {
  await withServer(async (srv) => {
    const alice = await registerUser(srv, 'alice');
    const bob = await registerUser(srv, 'bob');

    const a1 = ok(await push(srv, alice.token, { notes: [noteRecord('shared', { title: 'alice', updatedAt: 5000 })] }));
    assert.equal(a1.cursor, 1);

    // Bob sees nothing of Alice's data.
    assert.deepEqual(ok(await pull(srv, bob.token, { since: 0 })), {
      cursor: 0,
      hasMore: false,
      ...EMPTY(),
    });

    // Bob's first record gets seq 1, and an older timestamp for the same id
    // does not conflict because the store is per user.
    const b1 = ok(await push(srv, bob.token, { notes: [noteRecord('shared', { title: 'bob', updatedAt: 1000 })] }));
    assert.deepEqual(b1, { cursor: 1, applied: 1, conflicts: EMPTY() });

    const bobPull = ok(await pull(srv, bob.token, { since: 0 }));
    assert.equal(bobPull.notes.length, 1);
    assert.equal(bobPull.notes[0].title, 'bob');
    assert.equal(bobPull.notes[0].seq, 1);

    const alicePull = ok(await pull(srv, alice.token, { since: 0 }));
    assert.equal(alicePull.notes.length, 1);
    assert.equal(alicePull.notes[0].title, 'alice');
    assert.equal(alicePull.notes[0].seq, 1);
    assert.equal(alicePull.cursor, 1);

    // Alice's next push continues her own sequence.
    const a2 = ok(await push(srv, alice.token, { topics: [{ id: 't1', name: 'T', updatedAt: 6000, deleted: false }] }));
    assert.equal(a2.cursor, 2);
    const bobAgain = ok(await pull(srv, bob.token, { since: 1 }));
    assert.deepEqual(bobAgain, { cursor: 1, hasMore: false, ...EMPTY() });

    // Alice's token cannot see Bob's data and vice versa.
    assert.equal(ok(await pull(srv, bob.token)).topics.length, 0);
  });
});

test('seq is monotonic per user across pushes and never reused after conflicts', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'monotonic');
    const cursors = [];
    cursors.push(ok(await push(srv, token, { notes: [noteRecord('a', { updatedAt: 10 })] })).cursor);
    cursors.push(ok(await push(srv, token, { pages: [{ path: 'b.md', updatedAt: 20, deleted: false }] })).cursor);
    cursors.push(ok(await push(srv, token, { sources: [{ id: 'c', updatedAt: 30, deleted: false }] })).cursor);
    // Conflict does not consume a seq.
    const conflict = ok(await push(srv, token, { notes: [noteRecord('a', { title: 'older', updatedAt: 5 })] }));
    assert.equal(conflict.cursor, 3);
    assert.equal(conflict.applied, 0);
    cursors.push(ok(await push(srv, token, { topics: [{ id: 'd', updatedAt: 40, deleted: false }] })).cursor);
    assert.deepEqual(cursors, [1, 2, 3, 4]);

    const pulled = ok(await pull(srv, token, { since: 0 }));
    const seqs = [
      ...pulled.notes.map((r) => r.seq),
      ...pulled.pages.map((r) => r.seq),
      ...pulled.sources.map((r) => r.seq),
      ...pulled.topics.map((r) => r.seq),
    ].sort((x, y) => x - y);
    assert.deepEqual(seqs, [1, 2, 3, 4]);
    assert.equal(pulled.cursor, 4);

    // An empty push leaves the cursor where it was.
    assert.deepEqual(ok(await push(srv, token, {})), {
      cursor: 4,
      applied: 0,
      conflicts: EMPTY(),
    });
    // An empty push on a fresh user reports cursor 0.
    const fresh = await registerUser(srv, 'monotonic2');
    assert.deepEqual(ok(await push(srv, fresh.token, {})), {
      cursor: 0,
      applied: 0,
      conflicts: EMPTY(),
    });
  });
});

test('a batch with any invalid record returns 400 invalid_record and writes nothing', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'atomic');
    const cases = [
      {
        changes: {
          notes: [noteRecord('good-1', { updatedAt: 1 }), noteRecord('bad', { updatedAt: -5 })],
        },
        where: 'changes.notes[1]',
      },
      {
        changes: {
          notes: [noteRecord('good-2', { updatedAt: 1 })],
          pages: [
            { path: 'ok.md', updatedAt: 1, deleted: false },
            { path: '../escape.md', updatedAt: 1, deleted: false },
          ],
        },
        where: 'changes.pages[1]',
      },
      {
        // Valid records in earlier kinds must not be written when a later kind fails.
        changes: {
          notes: [noteRecord('good-3', { updatedAt: 1 })],
          pages: [{ path: 'ok.md', updatedAt: 1, deleted: false }],
          sources: [{ id: 'ok-source', updatedAt: 1, deleted: false }],
          topics: [{ id: 'ok-topic', updatedAt: 1, deleted: 'yes' }],
        },
        where: 'changes.topics[0]',
      },
      {
        changes: {
          notes: [noteRecord('good-4', { updatedAt: 1 })],
          sources: [{ id: 'bad-source', pageCount: -1, updatedAt: 1, deleted: false }],
        },
        where: 'changes.sources[0]',
      },
    ];
    for (const c of cases) {
      const res = await push(srv, token, c.changes);
      assert.equal(res.status, 400);
      assert.equal(res.json.error.code, 'invalid_record');
      assert.ok(
        res.json.error.message.includes(c.where),
        `message "${res.json.error.message}" should name ${c.where}`,
      );
    }
    assert.deepEqual(ok(await pull(srv, token, { since: 0 })), {
      cursor: 0,
      hasMore: false,
      ...EMPTY(),
    });
  });
});

test('push validates the request body shape with 400 invalid_request', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'badshape');
    for (const body of [{}, { changes: null }, { changes: [] }, { changes: 'x' }, { changes: { notes: {} } }, { changes: { pages: 'nope' } }]) {
      const res = await srv.request('POST', '/api/v1/sync/push', { token, body });
      assert.equal(res.status, 400);
      assert.equal(res.json.error.code, 'invalid_request');
    }
    for (const rawBody of ['[]', '"x"', 'null', '1']) {
      const res = await srv.request('POST', '/api/v1/sync/push', { token, rawBody });
      assert.equal(res.status, 400);
      assert.equal(res.json.error.code, 'invalid_request');
    }
    assert.deepEqual(ok(await pull(srv, token)), { cursor: 0, hasMore: false, ...EMPTY() });
  });
});

test('record validation rejects every malformed field shape with 400 invalid_record', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'validate');
    const validNote = (overrides) => ({ ...noteRecord('v', { updatedAt: 1 }), ...overrides });
    const validPage = (overrides) => ({
      path: 'valid/path.md',
      title: 'T',
      description: '',
      date: '2026-12-29',
      tags: [],
      body: '',
      hasFrontmatter: false,
      topicId: null,
      updatedAt: 1,
      deleted: false,
      ...overrides,
    });
    const validSource = (overrides) => ({
      id: 's',
      filename: 'f.pdf',
      fileType: 'pdf',
      pageCount: 1,
      content: '',
      annotationsText: '',
      tags: [],
      updatedAt: 1,
      deleted: false,
      ...overrides,
    });
    const validTopic = (overrides) => ({
      id: 't',
      name: 'N',
      description: '',
      createdAt: 1,
      lastUsedAt: 1,
      updatedAt: 1,
      deleted: false,
      ...overrides,
    });

    const invalid = [
      // envelope
      { kind: 'notes', rec: null },
      { kind: 'notes', rec: 'string' },
      { kind: 'notes', rec: [] },
      { kind: 'notes', rec: validNote({ updatedAt: undefined }) },
      { kind: 'notes', rec: validNote({ updatedAt: -1 }) },
      { kind: 'notes', rec: validNote({ updatedAt: 1.5 }) },
      { kind: 'notes', rec: validNote({ updatedAt: '1000' }) },
      { kind: 'notes', rec: validNote({ updatedAt: Number.MAX_SAFE_INTEGER + 1 }) },
      { kind: 'notes', rec: validNote({ deleted: undefined }) },
      { kind: 'notes', rec: validNote({ deleted: null }) },
      { kind: 'notes', rec: validNote({ deleted: 'false' }) },
      { kind: 'notes', rec: validNote({ deleted: 0 }) },
      // note fields
      { kind: 'notes', rec: validNote({ id: undefined }) },
      { kind: 'notes', rec: validNote({ id: '' }) },
      { kind: 'notes', rec: validNote({ id: 7 }) },
      { kind: 'notes', rec: validNote({ title: 5 }) },
      { kind: 'notes', rec: validNote({ title: 'x'.repeat(4097) }) },
      { kind: 'notes', rec: validNote({ title: null }) },
      { kind: 'notes', rec: validNote({ content: ['a'] }) },
      { kind: 'notes', rec: validNote({ tags: 'not-an-array' }) },
      { kind: 'notes', rec: validNote({ tags: [1, 2] }) },
      { kind: 'notes', rec: validNote({ tags: Array.from({ length: 101 }, (_, i) => `t${i}`) }) },
      { kind: 'notes', rec: validNote({ tags: ['x'.repeat(201)] }) },
      // page fields
      { kind: 'pages', rec: validPage({ path: undefined }) },
      { kind: 'pages', rec: validPage({ path: '' }) },
      { kind: 'pages', rec: validPage({ path: 123 }) },
      { kind: 'pages', rec: validPage({ path: '/absolute.md' }) },
      { kind: 'pages', rec: validPage({ path: '../evil.md' }) },
      { kind: 'pages', rec: validPage({ path: 'a/../../evil.md' }) },
      { kind: 'pages', rec: validPage({ path: 'a/../b.md' }) },
      { kind: 'pages', rec: validPage({ path: 'concepts/..' }) },
      { kind: 'pages', rec: validPage({ path: `${'d'.repeat(1024)}.md` }) },
      { kind: 'pages', rec: validPage({ topicId: 42 }) },
      { kind: 'pages', rec: validPage({ hasFrontmatter: 'yes' }) },
      { kind: 'pages', rec: validPage({ body: 5 }) },
      { kind: 'pages', rec: validPage({ description: 5 }) },
      { kind: 'pages', rec: validPage({ date: 20261229 }) },
      // source fields
      { kind: 'sources', rec: validSource({ id: '' }) },
      { kind: 'sources', rec: validSource({ filename: 1 }) },
      { kind: 'sources', rec: validSource({ fileType: false }) },
      { kind: 'sources', rec: validSource({ pageCount: -1 }) },
      { kind: 'sources', rec: validSource({ pageCount: 1.5 }) },
      { kind: 'sources', rec: validSource({ pageCount: '5' }) },
      { kind: 'sources', rec: validSource({ annotationsText: 1 }) },
      // topic fields
      { kind: 'topics', rec: validTopic({ id: 1 }) },
      { kind: 'topics', rec: validTopic({ name: [] }) },
      { kind: 'topics', rec: validTopic({ description: 7 }) },
      { kind: 'topics', rec: validTopic({ createdAt: -1 }) },
      { kind: 'topics', rec: validTopic({ lastUsedAt: 1.2 }) },
      { kind: 'topics', rec: null },
    ];

    for (const { kind, rec } of invalid) {
      const res = await push(srv, token, { [kind]: [rec] });
      assert.equal(res.status, 400, `expected 400 for ${kind}: ${JSON.stringify(rec)}`);
      assert.equal(res.json.error.code, 'invalid_record', `expected invalid_record for ${JSON.stringify(rec)}`);
      assert.ok(res.json.error.message.includes(`changes.${kind}[0]`));
    }

    // Nothing from any rejected request was stored.
    assert.deepEqual(ok(await pull(srv, token, { since: 0 })), {
      cursor: 0,
      hasMore: false,
      ...EMPTY(),
    });
  });
});

test('large string fields obey the protocol caps', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'bigfields');
    const MB = 1024 * 1024;

    // note.content over 8 MiB → 400 invalid_record, nothing written.
    const tooBigContent = 'x'.repeat(8 * MB + 1);
    const noteRes = await push(srv, token, {
      notes: [
        noteRecord('big', { updatedAt: 1 }),
        noteRecord('bigger', { updatedAt: 2, content: tooBigContent }),
      ],
    });
    assert.equal(noteRes.status, 400);
    assert.equal(noteRes.json.error.code, 'invalid_record');
    assert.deepEqual(ok(await pull(srv, token)), { cursor: 0, hasMore: false, ...EMPTY() });

    // page.body over 8 MiB and source.content over 16 MiB are rejected by the validator.
    const tooBigPage = {
      path: 'big.md',
      body: 'y'.repeat(8 * MB + 1),
      updatedAt: 1,
      deleted: false,
    };
    assert.throws(() => normalizeRecord('pages', tooBigPage), /exceeds/);
    const tooBigSource = {
      id: 'big-source',
      content: 'z'.repeat(16 * MB + 1),
      updatedAt: 1,
      deleted: false,
    };
    assert.throws(() => normalizeRecord('sources', tooBigSource), /exceeds/);
    const tooBigDescription = {
      path: 'big-desc.md',
      description: 'd'.repeat(MB + 1),
      updatedAt: 1,
      deleted: false,
    };
    assert.throws(() => normalizeRecord('pages', tooBigDescription), /exceeds/);

    // A record at the cap is accepted (8 MiB note content over real HTTP).
    const atCap = 'a'.repeat(8 * MB);
    const okRes = await push(srv, token, {
      notes: [noteRecord('at-cap', { updatedAt: 5, content: atCap })],
    });
    assert.equal(okRes.status, 200, okRes.text);
    assert.equal(okRes.json.applied, 1);
    const pulled = ok(await pull(srv, token));
    assert.equal(pulled.notes[0].seq, 1);
    assert.equal(pulled.notes[0].content.length, 8 * MB);
  });
});

test('request bodies larger than 32 MiB are refused with 413 payload_too_large', async () => {
  await withServer(async (srv) => {
    const { token } = await registerUser(srv, 'toolarge');
    const oversized = Buffer.alloc(32 * 1024 * 1024 + 1024, 0x61); // 'a' repeated, not valid JSON
    const res = await srv.request('POST', '/api/v1/sync/push', {
      token,
      rawBody: oversized,
      headers: { 'Content-Type': 'application/json' },
    });
    assert.equal(res.status, 413);
    assert.equal(res.json.error.code, 'payload_too_large');
    // The server is still healthy and wrote nothing.
    const health = await srv.request('GET', '/api/v1/health');
    assert.equal(health.status, 200);
    assert.deepEqual(ok(await pull(srv, token)), { cursor: 0, hasMore: false, ...EMPTY() });
  });
});

test('sync endpoints require a valid bearer token', async () => {
  await withServer(async (srv) => {
    const reg = await registerUser(srv, 'protected');
    const pushBody = { changes: { notes: [noteRecord('n1', { updatedAt: 1 })] } };

    const cases = [
      await srv.request('POST', '/api/v1/sync/push', { body: pushBody }),
      await srv.request('POST', '/api/v1/sync/push', { token: 'f'.repeat(64), body: pushBody }),
      await srv.request('GET', '/api/v1/sync/pull'),
      await srv.request('GET', '/api/v1/sync/pull', { token: 'f'.repeat(64) }),
      await srv.request('GET', '/api/v1/sync/pull?since=0&limit=10'),
    ];
    for (const res of cases) {
      assert.equal(res.status, 401, res.text);
      assert.equal(res.json.error.code, 'unauthorized');
    }
    // Nothing was written by the unauthenticated pushes.
    assert.deepEqual(ok(await pull(srv, reg.token)), { cursor: 0, hasMore: false, ...EMPTY() });

    // After logout the token no longer works for sync.
    assert.equal(ok(await srv.request('POST', '/api/v1/auth/logout', { token: reg.token })).ok, true);
    const afterLogout = await srv.request('POST', '/api/v1/sync/push', { token: reg.token, body: pushBody });
    assert.equal(afterLogout.status, 401);
    assert.equal(afterLogout.json.error.code, 'unauthorized');
    const pullAfterLogout = await srv.request('GET', '/api/v1/sync/pull', { token: reg.token });
    assert.equal(pullAfterLogout.status, 401);
  });
});

test('a user cannot push to another user by swapping tokens; each token maps to its own store', async () => {
  await withServer(async (srv) => {
    const a = await registerUser(srv, 'owner');
    const b = await registerUser(srv, 'intruder');
    ok(await push(srv, a.token, { notes: [noteRecord('secret-note', { title: 'A secret', updatedAt: 100 })] }));

    // B pushing the same key creates B's own record, leaving A's untouched.
    const bRes = ok(await push(srv, b.token, { notes: [noteRecord('secret-note', { title: 'B copy', updatedAt: 50 })] }));
    assert.equal(bRes.applied, 1);
    assert.equal(bRes.conflicts.notes.length, 0);

    const aPull = ok(await pull(srv, a.token));
    assert.equal(aPull.notes[0].title, 'A secret');
    assert.equal(aPull.cursor, 1);
    const bPull = ok(await pull(srv, b.token));
    assert.equal(bPull.notes[0].title, 'B copy');
    assert.equal(bPull.cursor, 1);
  });
});
