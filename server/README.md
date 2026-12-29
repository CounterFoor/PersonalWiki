# Plume Cloud — 云同步服务

Plume（PersonalWiki）的自托管云同步后端：零外部依赖（只用 Node.js 内置模块，`node:http` + `node:sqlite`），同时托管 `web/` 静态前端。协议以仓库根目录的 [`docs/cloud-sync-protocol.md`](../docs/cloud-sync-protocol.md) 为准。

## 运行环境

- Node.js >= 22.5（需要内置 `node:sqlite` 的 `DatabaseSync`；本机实测 Node v26.13.0）。
- 无任何 npm 依赖，不需要 `npm install`。

## 启动

```bash
cd server
node src/main.mjs        # 或 npm start
```

默认监听 `http://127.0.0.1:8787`。启动时只打印一行：

```
[plume-cloud] listening on http://127.0.0.1:8787 (db: .../server/data/plume-cloud.db, web: .../web)
```

收到 `SIGINT` / `SIGTERM` 时关闭 HTTP 服务与数据库后退出。

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `PLUME_CLOUD_HOST` | `127.0.0.1` | 监听地址；对外提供服务时建议保持本机监听，由反向代理暴露 |
| `PLUME_CLOUD_PORT` | `8787` | 监听端口；`0` 表示由系统分配随机端口（测试用） |
| `PLUME_CLOUD_DB` | `server/data/plume-cloud.db` | SQLite 数据文件路径，父目录不存在会自动创建；相对路径按当前工作目录解析 |
| `PLUME_CLOUD_WEB_DIR` | 仓库根的 `web/` | 静态前端目录；不存在时 `/` 返回占位提示页，API 仍正常 |
| `PLUME_CLOUD_TOKEN_TTL_DAYS` | `30` | 登录会话有效天数，可为小数；过期会话按未知 token 处理（401） |

非法的端口或 TTL 会在启动时报错退出。

## API 摘要

所有请求/响应均为 JSON（`Content-Type: application/json; charset=utf-8`）。所有非 2xx 响应都带 `{ "error": { "code": "...", "message": "..." } }`。需要鉴权的接口带 `Authorization: Bearer <token>`。

| 方法 | 路径 | 鉴权 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/v1/health` | 否 | `200 { ok: true, service: "plume-cloud", version: "1.0.0" }` |
| POST | `/api/v1/auth/register` | 否 | 请求 `{ username, password }`；`201 { token, user }`；用户名 3–64 位 `[A-Za-z0-9_.-]`（存为小写，大小写不敏感唯一），密码 8–256 字符；重复返回 `409 username_taken`，格式错 `400 invalid_request` |
| POST | `/api/v1/auth/login` | 否 | 请求 `{ username, password }`；`200 { token, user }`；用户不存在或密码错误统一返回 `401 invalid_credentials`（文案相同）；失败过多返回 `429 too_many_attempts` |
| POST | `/api/v1/auth/logout` | 是 | 吊销当前 token，`200 { ok: true }`，其他设备的 token 不受影响 |
| GET | `/api/v1/auth/me` | 是 | `200 { user: { id, username, createdAt } }`；缺失/未知/过期/已吊销 token 均 `401 unauthorized` |
| GET | `/api/v1/sync/pull?since=<cursor>&limit=<n>` | 是 | `since` 默认 0；`limit` 默认 500、最大 2000（超过按 2000 截断）。返回四类记录中 `seq > since` 的前 `limit` 条，按 `seq` 升序合并：`{ cursor, hasMore, notes, pages, sources, topics }`，每条记录带服务端分配的 `seq`，含墓碑（`deleted: true`）。`cursor` 为本次最后返回记录的 `seq`，空页时等于入参 `since` |
| POST | `/api/v1/sync/push` | 是 | 请求 `{ changes: { notes, pages, sources, topics } }`，缺省的数组视为空；单次最多 1000 条（超出返回 `400 too_many_changes`）。整批先校验、再在一个事务里写入；任意一条非法整批 `400 invalid_record` 且什么都不写。返回 `{ cursor, applied, conflicts }` |

### Push 冲突规则（LWW）

- 服务端没有该 `(user, kind, key)` 记录 → 写入，分配新 `seq`。
- `incoming.updatedAt > existing.updatedAt` → 覆盖（或写入墓碑），分配新 `seq`。
- `incoming.updatedAt < existing.updatedAt` → 冲突，保留服务端记录，并在 `conflicts.<kind>` 中返回服务端记录（带 `seq`）。
- `updatedAt` 相等：字段逐项相等 → 幂等空操作（不计入 `applied`、不占 `seq`、不算冲突）；否则 → 冲突，服务端胜出并返回服务端记录。
- `seq` 按用户单调递增，从 1 开始；冲突和幂等空操作不消耗 `seq`。`cursor` 为推送后该用户当前最大 `seq`（没有写入时为原值）。
- 墓碑永久保留，不会清理。

### 记录字段

- note：`id, title, content, tags[], updatedAt, deleted`
- page：`path, title, description, date, tags[], body, hasFrontmatter, topicId|null, updatedAt, deleted`；`path` 不得以 `/` 开头、不得包含 `..`
- source：`id, filename, fileType, pageCount, content, annotationsText, tags[], updatedAt, deleted`
- topic：`id, name, description, createdAt, lastUsedAt, updatedAt, deleted`

`updatedAt` 必须是非负整数（epoch 毫秒），`deleted` 必须是布尔值（信封字段，两条都必填）。可选字段缺省时服务端补默认值（空串 / 空数组 / `false` / `0` / `null`）。客户端私自带上的 `seq` 会被忽略。大小上限：`note.title` ≤ 4096 字符；`note.content`、`page.body` ≤ 8 MiB；`source.content` ≤ 16 MiB；`description`、`annotationsText` ≤ 1 MiB；`tags` ≤ 100 个、每个 ≤ 200 字符；`page.path` ≤ 1024 字符。任何请求体超过 32 MiB 返回 `413 payload_too_large`；非法 JSON 返回 `400 invalid_request`。静态资源与未知 `/api` 路由的 404/405 也返回同样结构的 JSON。

### 其它约定

- 鉴权错误统一 `401 unauthorized`，响应头带 `WWW-Authenticate: Bearer`。
- 所有 `/api/*` 响应带 CORS 头（`Access-Control-Allow-Origin: *`、`Access-Control-Allow-Headers: Content-Type, Authorization`、`Access-Control-Allow-Methods: GET, POST, OPTIONS`）；`OPTIONS` 返回 `204`。
- 未知的 `/api/*` 路由返回 `404 not_found`；已知路由用错方法返回 `405 method_not_allowed` 并带 `Allow` 头。

## 静态前端

- 服务 `web/` 目录：`/` → `web/index.html`；带扩展名的资源按扩展名设置 MIME（html / js / mjs / css / json / svg / png / jpg / ico / webp / woff2 / txt / map 等）。
- 不带扩展名的不存在路径回退到 `index.html`（SPA 路由）；带扩展名的缺失资源返回 `404` JSON。
- 路径穿越被拒绝：解码后若出现 `..` 段、NUL、反斜杠或指向 `webDir` 之外（含符号链接 `realpath` 校验）一律 `403 forbidden`；URL 解析阶段已被归一的 `..` 只会落在 `webDir` 内并按缺失文件处理。
- `web/` 不存在或没有 `index.html` 时，`/` 与 SPA 路径返回一个说明性的占位 HTML（200），带扩展名的资源仍旧 404，不会崩溃。
- API 路由优先于静态文件。

## 数据文件

- 默认 `server/data/plume-cloud.db`（SQLite，WAL 模式，运行时旁边会有 `-wal`、`-shm` 文件）；`server/.gitignore` 已忽略 `data/`。
- 表：`users`、`sessions`、`user_state`，以及按类型分表的 `notes`、`pages`、`sources`、`topics`，均以 `(user_id, key)` 为主键并带 `seq`、`deleted` 列；开启外键与 5 秒 busy timeout。
- 备份：停服后拷贝整个 `data/` 目录，或用 `sqlite3 plume-cloud.db ".backup backup.db"`；不要只拷 `.db` 而漏掉 `-wal`。
- 测试永远使用临时目录里的临时数据库与随机端口，不会碰这个文件。

## 测试

```bash
cd server
node --test test/        # 或 npm test
```

共 51 个测试（`test/auth.test.mjs`、`test/sync.test.mjs`、`test/static.test.mjs`、`test/config.test.mjs`），使用 `node:test` + `node:assert/strict`，通过 `createApp` / `startServer` 在随机端口起真实 HTTP 服务并用全局 `fetch` 请求。`test-support/` 是共用的测试辅助模块，命名上刻意不放进 `test/`，避免被 `node --test test/` 当成测试文件执行。

## 代码结构

```
server/
  package.json          # type: module，无依赖；scripts: start / test
  src/main.mjs          # 入口：读环境变量、启动、日志、SIGINT/SIGTERM
  src/app.mjs           # createApp / startServer 工厂与 HTTP 路由、JSON 解析、错误处理
  src/db.mjs            # SQLite 打开、PRAGMA、建表、事务
  src/auth.mjs          # scrypt 口令哈希、token、会话、登录失败限流
  src/sync.mjs          # pull / push（LWW）逻辑
  src/validate.mjs      # 请求体与记录的校验、规范化、上限
  src/static.mjs        # 静态文件、MIME、SPA 回退、防穿越、占位页
  src/errors.mjs        # HttpError
  test/                 # 测试
  test-support/         # 测试辅助（临时库、临时端口、注册用户等）
```

测试里可用 `createApp({ dbPath, webDir, tokenTtlDays, tokenTtlMs, rateLimit: { maxFailures, windowMs } })` 拿到 `{ server, db, auth, sync, limiter, webDir, close }`，或 `startServer(...)` 拿到 `{ server, app, host, port, url, close }`；`port` 传 0 即可绑定随机端口。

## 安全说明

- **口令**：scrypt，`N=16384, r=8, p=1`，每用户 16 字节随机盐，输出 64 字节；存为 `scrypt$<saltHex>$<hashHex>`；校验用 `timingSafeEqual`。未知用户也会做一次等价哈希，避免通过响应时间区分"用户不存在"与"密码错误"。
- **Token**：32 字节随机数的 64 位小写十六进制；数据库只存 `SHA-256(token)` 的十六进制；TTL 默认 30 天，过期即 401；登出只删当前 token 的会话。
- **登录限流**：内存滑动窗口，默认同一 `小写用户名 + 客户端 IP` 15 分钟内最多 10 次失败，之后即使密码正确也返回 `429 too_many_attempts`；成功后清零；进程重启即清空。IP 取自 TCP 连接的对端地址，**不信任** `X-Forwarded-For`。
- **日志**：启动只打印一行监听信息；不记录密码、token、Authorization 头；未预期的内部错误只在 stderr 打印错误栈。
- **SQL**：全部参数化查询。
- **静态文件**：只读 `webDir` 内的普通文件，`normalize` + `realpath` 双重校验，拒绝编码穿越、NUL 字节与符号链接逃逸；不列目录。

## 部署建议

- 默认只监听 `127.0.0.1:8787`，适合放在反向代理（Caddy / Nginx / Nginx Proxy Manager 等）后面由它终止 TLS，再 `proxy_pass http://127.0.0.1:8787`。直接对公网暴露请自行配置防火墙与 TLS（本服务自身不实现 HTTPS）。
- 反向代理需放行较大的请求体，例如 Nginx：`client_max_body_size 40m;`（服务端硬上限 32 MiB，单条 source.content 上限 16 MiB），并适当放宽 `proxy_read_timeout`。
- 走反向代理后所有登录在服务端看来都来自同一 IP，限流会按"用户名 + 代理 IP"合并计数；这是防暴力破解的本意，如需按真实客户端细分，请在代理层另做限流，不要直接信任客户端提供的转发头。
- SQLite 是单机文件库：建议单实例运行，并定期备份 `data/` 目录（见上）。多实例横向扩展需要换成共享数据库，当前不在范围内。
- 不要把 `server/data/` 放进静态目录或暴露到 Web；`web/` 可以部署到任意静态托管，只要它指向这个 API。
- 可选：用 systemd / Windows 服务 / pm2 守护 `node src/main.mjs`，并设置 `PLUME_CLOUD_DB` 指向持久化的数据卷。

## 实现取舍（与协议对照）

- 单次 push 超过 1000 条返回 `400 too_many_changes`（协议允许 `413 payload_too_large` 或 `400 too_many_changes`）。
- pull 的 `limit` 大于 2000 时按 2000 截断；`since` / `limit` 非非负整数返回 `400 invalid_request`；空字符串参数按默认值处理。
- `changes` 中未识别的 kind 键会被忽略（只处理 `notes/pages/sources/topics`）；`changes` 本身缺失或某 kind 不是数组返回 `400 invalid_request`。
- 超过 32 MiB 的请求体会先被读完（不缓存）再返回 `413`，避免客户端在上传途中收到连接重置；`Content-Length` 提前声明超限时同样处理。
- `deleted` 与 `updatedAt` 是必填信封字段：缺少 `deleted` 返回 `400 invalid_record` `"deleted must be a boolean"`。
- 静态路径上的非 `GET` / `HEAD` 请求返回 `405 method_not_allowed`（`Allow: GET, HEAD`）。
