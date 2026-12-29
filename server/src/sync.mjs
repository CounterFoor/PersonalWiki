import { KINDS, withTransaction } from './db.mjs';
import { recordsEqual } from './validate.mjs';

/*
 * Per-kind mapping between canonical protocol records and SQLite rows.
 * Table and column names are constants defined here, never user input.
 */
const DESCRIPTORS = {
  notes: {
    table: 'notes',
    keyField: 'id',
    columns: ['id', 'title', 'content', 'tags', 'updated_at', 'deleted'],
    values(rec) {
      return [rec.id, rec.title, rec.content, JSON.stringify(rec.tags), rec.updatedAt, rec.deleted ? 1 : 0];
    },
    fromRow(row, includeSeq) {
      const rec = {
        id: row.id,
        title: row.title,
        content: row.content,
        tags: JSON.parse(row.tags),
        updatedAt: row.updated_at,
        deleted: row.deleted === 1,
      };
      if (includeSeq) rec.seq = row.seq;
      return rec;
    },
  },
  pages: {
    table: 'pages',
    keyField: 'path',
    columns: [
      'path',
      'title',
      'description',
      'date',
      'tags',
      'body',
      'has_frontmatter',
      'topic_id',
      'updated_at',
      'deleted',
    ],
    values(rec) {
      return [
        rec.path,
        rec.title,
        rec.description,
        rec.date,
        JSON.stringify(rec.tags),
        rec.body,
        rec.hasFrontmatter ? 1 : 0,
        rec.topicId,
        rec.updatedAt,
        rec.deleted ? 1 : 0,
      ];
    },
    fromRow(row, includeSeq) {
      const rec = {
        path: row.path,
        title: row.title,
        description: row.description,
        date: row.date,
        tags: JSON.parse(row.tags),
        body: row.body,
        hasFrontmatter: row.has_frontmatter === 1,
        topicId: row.topic_id === undefined ? null : row.topic_id,
        updatedAt: row.updated_at,
        deleted: row.deleted === 1,
      };
      if (includeSeq) rec.seq = row.seq;
      return rec;
    },
  },
  sources: {
    table: 'sources',
    keyField: 'id',
    columns: [
      'id',
      'filename',
      'file_type',
      'page_count',
      'content',
      'annotations_text',
      'tags',
      'updated_at',
      'deleted',
    ],
    values(rec) {
      return [
        rec.id,
        rec.filename,
        rec.fileType,
        rec.pageCount,
        rec.content,
        rec.annotationsText,
        JSON.stringify(rec.tags),
        rec.updatedAt,
        rec.deleted ? 1 : 0,
      ];
    },
    fromRow(row, includeSeq) {
      const rec = {
        id: row.id,
        filename: row.filename,
        fileType: row.file_type,
        pageCount: row.page_count,
        content: row.content,
        annotationsText: row.annotations_text,
        tags: JSON.parse(row.tags),
        updatedAt: row.updated_at,
        deleted: row.deleted === 1,
      };
      if (includeSeq) rec.seq = row.seq;
      return rec;
    },
  },
  topics: {
    table: 'topics',
    keyField: 'id',
    columns: ['id', 'name', 'description', 'created_at', 'last_used_at', 'updated_at', 'deleted'],
    values(rec) {
      return [
        rec.id,
        rec.name,
        rec.description,
        rec.createdAt,
        rec.lastUsedAt,
        rec.updatedAt,
        rec.deleted ? 1 : 0,
      ];
    },
    fromRow(row, includeSeq) {
      const rec = {
        id: row.id,
        name: row.name,
        description: row.description,
        createdAt: row.created_at,
        lastUsedAt: row.last_used_at,
        updatedAt: row.updated_at,
        deleted: row.deleted === 1,
      };
      if (includeSeq) rec.seq = row.seq;
      return rec;
    },
  },
};

function emptyByKind() {
  return { notes: [], pages: [], sources: [], topics: [] };
}

export function createSyncService({ db }) {
  const stmts = {
    getSeq: db.prepare('SELECT seq FROM user_state WHERE user_id = ?'),
    initSeq: db.prepare('INSERT OR IGNORE INTO user_state (user_id, seq) VALUES (?, 0)'),
    setSeq: db.prepare('UPDATE user_state SET seq = ? WHERE user_id = ?'),
    pull: {},
    get: {},
    insert: {},
    update: {},
  };

  for (const kind of KINDS) {
    const d = DESCRIPTORS[kind];
    const placeholders = d.columns.map(() => '?').join(', ');
    stmts.pull[kind] = db.prepare(
      `SELECT * FROM ${d.table} WHERE user_id = ? AND seq > ? ORDER BY seq ASC LIMIT ?`,
    );
    stmts.get[kind] = db.prepare(`SELECT * FROM ${d.table} WHERE user_id = ? AND key = ?`);
    stmts.insert[kind] = db.prepare(
      `INSERT INTO ${d.table} (user_id, key, ${d.columns.join(', ')}, seq) VALUES (?, ?, ${placeholders}, ?)`,
    );
    stmts.update[kind] = db.prepare(
      `UPDATE ${d.table} SET ${d.columns.map((c) => `${c} = ?`).join(', ')}, seq = ? WHERE user_id = ? AND key = ?`,
    );
  }

  return {
    /**
     * GET /api/v1/sync/pull
     * @param {string} userId
     * @param {{since: number, limit: number}} query
     */
    pull(userId, { since, limit }) {
      const candidates = [];
      for (const kind of KINDS) {
        // Fetch one extra row per kind so we can tell whether more records
        // with seq > the page's cursor exist.
        const rows = stmts.pull[kind].all(userId, since, limit + 1);
        for (const row of rows) {
          candidates.push({ kind, seq: row.seq, row });
        }
      }
      candidates.sort((a, b) => a.seq - b.seq);
      const hasMore = candidates.length > limit;
      const selected = hasMore ? candidates.slice(0, limit) : candidates;

      const result = { cursor: since, hasMore, ...emptyByKind() };
      for (const item of selected) {
        result[item.kind].push(DESCRIPTORS[item.kind].fromRow(item.row, true));
        result.cursor = item.seq;
      }
      return result;
    },

    /**
     * POST /api/v1/sync/push
     * @param {string} userId
     * @param {{notes: object[], pages: object[], sources: object[], topics: object[]}} changes
     *        already validated and canonicalized by validatePushBody
     */
    push(userId, changes) {
      return withTransaction(db, () => {
        stmts.initSeq.run(userId);
        const stateRow = stmts.getSeq.get(userId);
        let currentSeq = stateRow ? stateRow.seq : 0;
        const startSeq = currentSeq;
        let applied = 0;
        const conflicts = emptyByKind();

        for (const kind of KINDS) {
          const d = DESCRIPTORS[kind];
          for (const incoming of changes[kind]) {
            const keyValue = incoming[d.keyField];
            const existingRow = stmts.get[kind].get(userId, keyValue);

            if (!existingRow) {
              currentSeq += 1;
              stmts.insert[kind].run(userId, keyValue, ...d.values(incoming), currentSeq);
              applied += 1;
              continue;
            }

            if (incoming.updatedAt > existingRow.updated_at) {
              currentSeq += 1;
              stmts.update[kind].run(...d.values(incoming), currentSeq, userId, keyValue);
              applied += 1;
            } else if (incoming.updatedAt < existingRow.updated_at) {
              conflicts[kind].push(d.fromRow(existingRow, true));
            } else {
              // Equal updatedAt: identical record is an idempotent no-op,
              // anything different is a conflict that the server wins.
              const existing = d.fromRow(existingRow, false);
              if (!recordsEqual(kind, incoming, existing)) {
                conflicts[kind].push(d.fromRow(existingRow, true));
              }
            }
          }
        }

        if (currentSeq !== startSeq) {
          stmts.setSeq.run(currentSeq, userId);
        }
        return { cursor: currentSeq, applied, conflicts };
      });
    },
  };
}
