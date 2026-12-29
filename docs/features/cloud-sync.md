# 云端同步 · Cloud Sync

> 状态：已实现（服务端 + Web 客户端 + KMP 客户端集成）。协议契约见 [cloud-sync-protocol.md](../cloud-sync-protocol.md)。

羽记/Plume 默认是本地优先（local-first）的：所有内容先写进本机存储，不依赖网络。
云端同步在它之上加了一层**可选**的备份与多端同步能力：你可以自己运行一个轻量云服务，
然后在 **桌面端（Windows/macOS/Linux）、Android 和任意现代浏览器**上登录同一个账号，
笔记、Wiki 页面、来源文档与主题就会在各端汇聚。iOS / 鸿蒙端的接入状态见下表与「客户端行为」。

## 组成

| 部分 | 位置 | 说明 |
| --- | --- | --- |
| 云服务 | `server/` | Node.js（≥22.5，推荐 26）零依赖服务，内置 SQLite 存储，可用 `node src/main.mjs` 直接启动 |
| Web 客户端 | `web/` | 零构建、零依赖的响应式 PWA，由云服务在 `/` 同源托管，桌面与手机浏览器都能用 |
| KMP 客户端 | `composeApp/.../cloud/` + 各平台 actual | 内嵌在桌面 / Android 应用中（均通过编译；桌面端有真实服务端到端用例）；iOS 传输为 `NSURLSession` 实现但尚未在 macOS/Xcode 编译验证；鸿蒙端仅写入源码，传输层未接入 |

## 快速开始

```sh
cd server
node src/main.mjs
```

看到 `plume-cloud listening on http://127.0.0.1:8787` 后，浏览器打开 <http://127.0.0.1:8787>：
注册账号，就能直接写笔记、建 Wiki 页面、管理主题与来源，内容实时保存在浏览器本地并同步到服务端。

在桌面端或手机端应用里：`设置 → 云同步`，填入服务地址（如 `http://127.0.0.1:8787`）与账号密码，
点「登录」或「注册并登录」。桌面端会立即把本机已有的全部内容上传到你的账号；之后每次本地修改都会
自动同步。局域网内多台设备访问同一台机器时，把 `PLUME_CLOUD_HOST` 设为 `0.0.0.0`（或反向代理到公网时
配置 HTTPS）。

### 服务端环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `PLUME_CLOUD_HOST` | `127.0.0.1` | 监听地址 |
| `PLUME_CLOUD_PORT` | `8787` | 监听端口 |
| `PLUME_CLOUD_DB` | `server/data/plume-cloud.db` | SQLite 数据文件路径 |
| `PLUME_CLOUD_WEB_DIR` | 仓库 `web/` | Web 客户端静态资源目录 |
| `PLUME_CLOUD_TOKEN_TTL_DAYS` | `30` | 登录令牌有效天数 |

## 同步的是什么

同步四类记录，每类都以「最后写入者胜出」（LWW，按 `updatedAt` 毫秒时间戳）合并：

- **笔记** `notes`：`id, title, content, updatedAt, tags`
- **Wiki 页面** `pages`：`path, title, description, date, tags, body, updatedAt, hasFrontmatter, topicId`
- **来源文档** `sources`：`id, filename, fileType, pageCount, content, annotationsText, tags, updatedAt`
- **主题** `topics`：`id, name, description, createdAt, lastUsedAt`

删除不会立刻消失，而是写成墓碑（tombstone，`deleted: true` + `updatedAt`）传给其他端，
所以删掉的东西不会在下次同步时「复活」。已删除的记录只保留墓碑，不保留正文。

冲突规则（两端都改了同一条记录）：

1. `updatedAt` 更大的一端胜出；
2. 时间戳完全相同且内容完全相同 → 幂等，不算冲突；
3. 时间戳完全相同但内容不同 → **服务端胜出**，客户端采用服务端版本并提示「N 条冲突已采用云端版本」。

服务端给每个用户的记录分配全局单调递增的 `seq`；客户端用游标（cursor）增量拉取，
每页最多 500 条，循环到 `hasMore=false` 为止。

## 协议速览

所有接口都在 `/api/v1` 下，JSON 请求/响应，除 `health` 与认证接口外都需要 `Authorization: Bearer <token>`。

| 方法 | 路径 | 作用 |
| --- | --- | --- |
| GET | `/api/v1/health` | 健康检查 |
| POST | `/api/v1/auth/register` | 注册并返回令牌 |
| POST | `/api/v1/auth/login` | 登录并返回令牌 |
| POST | `/api/v1/auth/logout` | 注销当前令牌 |
| GET | `/api/v1/auth/me` | 当前用户信息 |
| GET | `/api/v1/sync/pull?since=<seq>&limit=<n>` | 增量拉取（含墓碑） |
| POST | `/api/v1/sync/push` | 批量推送变更，返回游标、已应用条数与冲突 |

运行 `cd server && npm test`（即 `node --test test/`）会跑完整的服务端测试。

## 客户端行为

- **本地优先**：所有编辑先写本地，再异步推送。离线也能正常使用，联网后自动补传。
- 修改会立刻标记为脏数据（dirty）。本地编辑后约 1.5 秒防抖自动同步，另外在联网恢复、窗口重新聚焦
  以及登录状态下每 30 秒触发一次同步；也可以点「立即同步」。
- 首次登录/注册（或同一账号重新登录）成功后，会把本机已有的全部记录标记为待上传，再执行一次同步，
  从而完成「把本地库备份上云」；首次启动自带的演示内容（未改动的示例笔记、百科页、资料与知识网络）不算用户数据，不会上传。
- 换成另一个账号登录时不会批量上传本机资料，只拉取新账号云端已有的内容，避免把上一个账号留在本机的数据传到新账号的云端。
- 拉取应用远端记录时按 LWW 与本地待推送的脏记录比较：本地脏记录更新则跳过本轮覆盖、留待下次推送上传；远端相等或更新才覆盖本地并清脏。
- 编辑百科页面正文会保留页面已有的话题归属。
- 令牌失效（HTTP 401）时清掉令牌、保留本地数据与未上传的改动，提示重新登录。登录后自动继续。
- 令牌与游标、脏数据表保存在各平台自己的状态文件里（桌面：数据目录下 `cloud-sync.json`；
  Android：`SharedPreferences("plume_cloud")`；iOS：`UserDefaults` 键 `plume.cloud.state`；
  浏览器：IndexedDB 按「服务地址 + 用户名」分命名空间）。退出登录会清空令牌、游标与脏数据表，不动本地内容。
- **鸿蒙端**：核心同步逻辑与鸿蒙端接入源码已写入 `harmony/shared` 源码集，但本轮未构建鸿蒙工程验证；
  HTTP 传输尚未接入（使用占位传输），界面会显示「当前平台暂不支持云端同步」；后续通过 `CloudTransport` 接入 HarmonyOS 的网络能力即可启用。

## 安全说明

- 密码使用 `scrypt`（N=16384, r=8, p=1）加每用户随机盐存储；服务端只保存令牌的 SHA-256 摘要。
- 登录失败有频率限制；错误提示不区分「用户不存在」与「密码错误」。
- SQLite 使用参数化查询与 WAL；所有同步查询都按 `user_id` 隔离。
- 默认只监听 `127.0.0.1`。暴露到公网前请放在带 TLS 的反向代理后面，并妥善保护数据库文件。
- 云端目前保存的是**明文正文**（服务端不做端到端加密），敏感内容请先自行加密或不要上传。

## 已知限制

- 同步粒度是整条记录（笔记正文、页面正文等整体覆盖），不做逐行合并。
- 同一账号同时在多台设备上修改同一条记录时，较旧的一端会被较新的一端覆盖（LWW），没有手动冲突合并界面。
- 本机本地库不按账号分区：换账号登录后，新账号的云端内容会与本机已有内容合并显示；在本机所做的编辑只会上传到当前登录的账号。
- 服务端没有注册邮箱验证、找回密码与用户管理界面；同一台服务器上的账号即数据隔离单位。
- Web 客户端需要浏览器支持 IndexedDB 与 ES2020（近几年的 Chrome / Edge / Firefox / Safari 均可）。
- HarmonyOS 端传输层未接入（见上）。
