# Plume Cloud Sync Protocol v1

This document is the single source of truth for the cloud service (`server/`),
the web client (`web/`) and the in-app cloud client
(`composeApp/src/commonMain/kotlin/com/asd/plume/cloud/`). Every side must match
this file exactly. If something here is wrong, report it instead of inventing a
different shape.

## 1. Overview

- Transport: HTTP/1.1, JSON UTF-8 (`Content-Type: application/json; charset=utf-8`).
- Base path: `/api/v1` on the same origin as the web client (default port `8787`).
- Auth: opaque bearer token. Protected endpoints require
  `Authorization: Bearer <token>`.
- The cloud stores one independent copy of a user's library per user account.
- The service is the sync hub; every client (web, desktop, Android, iOS,
  HarmonyOS) keeps a local copy and syncs through the same endpoints.
- Local-first: clients never block the editor on the network. They mark local
  changes dirty, push them, then pull changes since the last cursor.

## 2. Records

All timestamps are epoch **milliseconds** (integer). All record kinds share a
common sync envelope:

```json
{ "updatedAt": 1767000000000, "deleted": false }
```

`seq` is added by the server on pull/conflict responses; clients must ignore it
on input. `deleted: true` marks a tombstone.

### 2.1 note (`notes`)

```json
{
  "id": "note-1",
  "title": "Title",
  "content": "Markdown body",
  "tags": ["a", "b"],
  "updatedAt": 1767000000000,
  "deleted": false
}
```

### 2.2 page (`pages`) — wiki page

```json
{
  "path": "concepts/attention.md",
  "title": "Attention",
  "description": "Short description",
  "date": "2026-12-29",
  "tags": ["ml"],
  "body": "Markdown body",
  "hasFrontmatter": true,
  "topicId": null,
  "updatedAt": 1767000000000,
  "deleted": false
}
```

### 2.3 source (`sources`) — wiki source document

```json
{
  "id": "src:attention.pdf",
  "filename": "attention.pdf",
  "fileType": "pdf",
  "pageCount": 15,
  "content": "Extracted text",
  "annotationsText": "Highlights",
  "tags": ["paper"],
  "updatedAt": 1767000000000,
  "deleted": false
}
```

### 2.4 topic (`topics`) — knowledge network

```json
{
  "id": "topic-1",
  "name": "Machine Learning",
  "description": "",
  "createdAt": 1767000000000,
  "lastUsedAt": 1767000000000,
  "updatedAt": 1767000000000,
  "deleted": false
}
```

`updatedAt` for a topic is a sync-only field; clients derive it as
`max(lastUsedAt, createdAt)` when dirty (or keep the last value they pushed).

Primary keys (per user): note `id`, page `path`, source `id`, topic `id`.
A tombstone pushed by a client may omit all non-key fields, e.g.
`{ "id": "note-1", "updatedAt": 1767000000000, "deleted": true }`.

## 3. Auth endpoints

### `POST /api/v1/auth/register`

Request: `{ "username": "alice", "password": "secret123" }`

- username: 3–64 chars, `[A-Za-z0-9_.-]`, case-insensitive unique (stored lower-case).
- password: 8–256 chars.
- 201 response: `{ "token": "<64 hex chars>", "user": { "id": "...", "username": "alice", "createdAt": 1767000000000 } }`
- 400 `invalid_request` on bad input, 409 `username_taken` if it exists.

### `POST /api/v1/auth/login`

Request: `{ "username": "...", "password": "..." }`

- 200 response: same shape as register.
- 401 `invalid_credentials` on wrong username or password (same code for both).
- 429 `too_many_attempts` after repeated failures (simple in-memory limiter is fine).

### `POST /api/v1/auth/logout` (auth required)

- 200 `{ "ok": true }`, revokes the presented token only.

### `GET /api/v1/auth/me` (auth required)

- 200 `{ "user": { "id": "...", "username": "...", "createdAt": 0 } }`
- 401 `unauthorized` when the token is missing, unknown, expired or revoked.

### Tokens

- Generate 32 random bytes, return as 64-char lowercase hex. Store only
  SHA-256(token) in the database.
- TTL 30 days (configurable). Expired tokens behave like unknown tokens (401).

## 4. Sync endpoints (auth required)

### 4.1 Pull — `GET /api/v1/sync/pull?since=<cursor>&limit=<n>`

- `since` integer cursor, default `0`.
- `limit` integer page size, default `500`, max `2000`.
- Returns all records whose server `seq > since`, ascending by `seq`, across all
  four kinds; at most `limit` records in total.
- Response 200:

```json
{
  "cursor": 42,
  "hasMore": false,
  "notes": [ /* records with seq */ ],
  "pages": [],
  "sources": [],
  "topics": []
}
```

- `cursor` is the `seq` of the last returned record, or the input `since` when
  there are none. `hasMore` is true when more records with `seq > cursor` exist.
- Every returned record carries its `seq` (integer) in addition to the fields
  in §2.

### 4.2 Push — `POST /api/v1/sync/push`

Request:

```json
{
  "changes": {
    "notes": [ /* full records, with updatedAt/deleted */ ],
    "pages": [],
    "sources": [],
    "topics": []
  }
}
```

- Missing kind arrays mean empty. At most 1000 records per request (413
  `payload_too_large` or 400 `too_many_changes`).
- All records are validated before anything is applied. One invalid record
  rejects the whole batch with 400 `invalid_record` and nothing is written.
- Processing is atomic (one transaction per request).
- Conflict rule per record (last-write-wins by `updatedAt`, server wins ties):
  - no existing row for (user, kind, key) → apply.
  - `incoming.updatedAt > existing.updatedAt` → apply (overwrite or create
    tombstone).
  - `incoming.updatedAt < existing.updatedAt` → conflict; keep existing; return
    the existing record (with `seq`) in `conflicts`.
  - equal `updatedAt`: if the incoming record is field-for-field equal to the
    existing one → idempotent no-op (not counted, no seq bump, not a conflict);
    otherwise → conflict, server wins.
- Each applied record receives a fresh per-user `seq` (monotonic, starting 1).
  Idempotent no-ops and conflicts do not consume a seq.
- Response 200:

```json
{
  "cursor": 57,
  "applied": 3,
  "conflicts": { "notes": [], "pages": [], "sources": [], "topics": [] }
}
```

- `cursor` is the user's current max seq after the push (or the previous max if
  nothing was applied). `applied` is the count of records written.
- Tombstones (`deleted: true`) are stored as rows with a new `seq` and are
  returned by pull forever (v1 does not purge them).

### 4.3 Health — `GET /api/v1/health` (no auth)

- 200 `{ "ok": true, "service": "plume-cloud", "version": "1.0.0" }`.

## 5. Errors

Every non-2xx response has a JSON body:

```json
{ "error": { "code": "unauthorized", "message": "Missing or invalid token" } }
```

Codes used: `invalid_request`, `invalid_credentials`, `username_taken`,
`unauthorized`, `forbidden`, `not_found`, `method_not_allowed`, `too_many_attempts`,
`invalid_record`, `too_many_changes`, `payload_too_large`, `internal_error`.

HTTP status mapping: 400 validation, 401 auth, 404 unknown route, 405 wrong
method, 409 username taken, 413 body too large, 429 rate limited, 500 internal.
Unknown routes under `/api/` return JSON 404; unknown paths outside `/api/` fall
back to the static web client (SPA).

## 6. Static web client

The server serves the repository's `web/` directory at `/` (index.html). API
routes take precedence. The web client uses relative `/api/v1` URLs by default
so it works on any host/port. CORS is enabled for `/api/*`:

- `Access-Control-Allow-Origin: *`
- `Access-Control-Allow-Headers: Content-Type, Authorization`
- `Access-Control-Allow-Methods: GET, POST, OPTIONS`
- `OPTIONS` requests return 204.

## 7. Sizing / limits

- Request body hard cap: 32 MiB (413 above it).
- String field caps (400 `invalid_record` above them): note.title ≤ 4096,
  note.content / page.body ≤ 8 MiB, source.content ≤ 16 MiB, tags ≤ 100 entries
  of ≤ 200 chars, page.path ≤ 1024 and must not start with `/` or contain `..`,
  description/annotationsText ≤ 1 MiB.
- `deleted` must be a boolean; `updatedAt` a non-negative integer.

## 8. Client sync algorithm (all clients)

1. Local edits go to the local repository immediately and mark the record dirty
   (kind + key + `updatedAt`, plus a tombstone flag for deletes). Dirty state
   and the last cursor persist locally.
2. `syncNow` (serialized by a mutex):
   a. Build push payload from dirty records: read current local record (or use
      the stored tombstone). Send `POST /sync/push`.
   b. For every record in `conflicts`: apply the server copy locally (it is the
      winner) and clear that record's dirty flag. Report the keys as conflicts.
   c. Clear dirty flags for all records that were applied (any dirty record that
      was sent and did not come back as a conflict).
   d. Loop `GET /sync/pull?since=<cursor>` until `hasMore` is false; apply each
      record locally (upsert, or delete when `deleted`), advance the cursor.
      Applying remote records must **not** mark them dirty.
   e. Persist state (`cursor`, dirty map, last sync time).
3. A 401 on push/pull keeps the local data, marks the session as needing login
   and surfaces the error; local edits continue offline.
4. Conflicts are resolved server-side (server wins) and surfaced to the user as
   "N 条冲突已采用云端版本".

## 9. KMP client core API (contract between core, platform and UI)

Package `com.asd.plume.cloud` in `composeApp/src/commonMain/kotlin/com/asd/plume/cloud/`.

```kotlin
data class CloudHttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)
data class CloudHttpResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
)
interface CloudTransport {
    suspend fun send(request: CloudHttpRequest): CloudHttpResponse
}
class CloudTransportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Persists one opaque JSON string (session + cursor + dirty keys). */
interface CloudStateStore {
    fun read(): String?
    fun write(value: String)
    fun clear()
}
class InMemoryCloudStateStore : CloudStateStore
object UnavailableCloudTransport : CloudTransport  // throws CloudTransportException
```

Platform factories (implemented in each platform source set, package
`com.asd.plume.cloud`):

- `desktopMain`, `androidMain`, `iosMain`, `ohosMain` (under
  `harmony/shared/src/ohosMain/kotlin/com/asd/plume/cloud/`):
  `fun createPlatformCloudTransport(): CloudTransport`
- `desktopMain`: `class FileCloudStateStore(file: java.io.File) : CloudStateStore`
- `androidMain`: `class SharedPreferencesCloudStateStore(prefs: android.content.SharedPreferences) : CloudStateStore`
- `iosMain`: `class UserDefaultsCloudStateStore : CloudStateStore`
- `ohosMain`: `class OhosFileCloudStateStore(path: String) : CloudStateStore`

Service in commonMain:

```kotlin
enum class CloudRecordKind { Notes, Pages, Sources, Topics }

sealed interface CloudSyncState {
    data object Disabled : CloudSyncState
    data class SignedOut(val serverUrl: String = "") : CloudSyncState
    data class Syncing(val serverUrl: String, val username: String) : CloudSyncState
    data class Synced(val serverUrl: String, val username: String, val lastSyncAt: Long) : CloudSyncState
    data class Failed(val serverUrl: String, val username: String?, val message: String) : CloudSyncState
}

data class CloudSyncResult(
    val ok: Boolean,
    val pushed: Int = 0,
    val pulled: Int = 0,
    val conflicts: Int = 0,
    val message: String = "",
)

class CloudSyncService(
    private val notes: NoteRepository,          // raw delegate repositories
    private val wiki: WikiRepository,
    private val topics: TopicRepository,
    private val transport: CloudTransport,
    private val stateStore: CloudStateStore,
) {
    val state: StateFlow<CloudSyncState>
    val busy: StateFlow<Boolean>
    fun restore()                                   // load persisted state; safe to call once at startup
    suspend fun register(serverUrl: String, username: String, password: String): CloudSyncResult
    suspend fun login(serverUrl: String, username: String, password: String): CloudSyncResult
    suspend fun logout(): CloudSyncResult
    suspend fun syncNow(): CloudSyncResult
    fun markDirty(kind: CloudRecordKind, key: String, deleted: Boolean = false, updatedAt: Long = ???) // nowMillis() default
    fun wrapNotes(delegate: NoteRepository): NoteRepository   // marks dirty on upsert/delete
    fun wrapWiki(delegate: WikiRepository): WikiRepository    // marks dirty on writePage/upsertPage/setPageTopic/deletePage/upsertSource/deleteSource
    fun wrapTopics(delegate: TopicRepository): TopicRepository // marks dirty on ensure/rename/delete/markUsed
}
```

- `register`/`login`: validate URL (trim trailing `/`), call the auth endpoint,
  save `{serverUrl, username, token, cursor: 0}` only on success, then mark all
  existing local records dirty (so local data gets backed up on first sync) and
  run `syncNow()`. Switching account resets cursor/dirty map.
- `syncNow` without a token returns `CloudSyncResult(ok = false, message = "未登录")`
  and leaves state `SignedOut`.
- `logout` calls the server (best effort), clears token/cursor/dirty, state
  `SignedOut`.
- `TopicRepository` gains `suspend fun upsert(topic: Topic)` (needed to apply
  remote topics); implement it in `InMemoryTopicRepository`,
  `SqlDelightTopicRepository` and harmony `FileTopicRepository`.
- `CloudSyncService` must not depend on Compose, platform APIs, or any new
  library; it uses only commonMain plus `kotlinx.coroutines` (already present).

## 10. Wiring expectations (AppContainer)

- `AppContainer` gains `val cloudSync: CloudSyncService` (default built from
  in-memory repos + `UnavailableCloudTransport` + `InMemoryCloudStateStore` in
  `DefaultAppContainer`).
- Persisted platform containers pass raw repositories, a platform transport and
  a real state store. The repositories exposed on the container are the wrapped
  ones (`wrapNotes`, `wrapWiki`, `wrapTopics`), so every UI write marks dirty.
- HarmonyOS: use `OhosFileCloudStateStore` and (initially)
  `UnavailableCloudTransport` unless a POSIX HTTP implementation is provided;
  the UI must show the transport error message clearly when sync is attempted.
- Desktop state file: `<dataDir>/cloud-sync.json`. Android: SharedPreferences
  file `plume_cloud`. iOS: `NSUserDefaults` key `plume.cloud.state`.

## 11. Security notes

- Passwords: `crypto.scrypt` with per-user random 16-byte salt, N=16384, r=8,
  p=1, 64-byte key; store `scrypt$<saltHex>$<hashHex>`; verify with
  `timingSafeEqual`.
- Tokens: random 32 bytes hex; store SHA-256 hex only; expiry 30 days.
- Constant response for login failure; never echo passwords/tokens in logs.
- SQL via parameterized statements only.
- Server binds `127.0.0.1` by default; set `PLUME_CLOUD_HOST=0.0.0.0` for LAN.
- Static file serving must normalize paths and refuse traversal outside `web/`.
