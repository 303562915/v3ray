# Appwrite 分享备份：一次性配置

App 的「分享备份」不走用户登录，直接匿名 REST 连 Appwrite。所以服务端必须先存在数据库、表、列、索引和存储桶，否则客户端只会拿到 404/401。

本文件是这套资源的一次性配置说明。配置脚本：[`tools/appwrite-backup-share.ps1`](../tools/appwrite-backup-share.ps1)；CI 入口：[`.github/workflows/appwrite-provision.yml`](../.github/workflows/appwrite-provision.yml)。

## 1. 客户端依赖的常量

全部来自 `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt`，脚本的默认值与之逐字相同：

| 常量 | 值 |
|---|---|
| `BACKUP_CLOUD_BASE_URL` | `https://sgp.cloud.appwrite.io/v1` |
| `BACKUP_CLOUD_PROJECT_ID` | `v3ray-app-list` |
| `BACKUP_CLOUD_DATABASE_ID` | `app-list`（免费方案只允许 1 个数据库，复用现有库） |
| `BACKUP_CLOUD_TABLE_ID` | `backup-shares` |
| `BACKUP_CLOUD_BUCKET_ID` | `backup-share` |

## 2. 一条命令

```powershell
$env:APPWRITE_API_KEY = '<Appwrite API key>'
pwsh tools/appwrite-backup-share.ps1
```

先看将要发的请求（不发网络请求）：

```powershell
pwsh tools/appwrite-backup-share.ps1 -DryRun
```

参数：`-ApiKey`（或 `$env:APPWRITE_API_KEY`）、`-Endpoint`、`-ProjectId`、`-DryRun`，另有 `-DatabaseId` / `-TableId` / `-BucketId` / `-MaximumFileSize` 供改名前使用（默认值就是上表的 ID，正常不需要动）。

API key 需要在 Appwrite Console → 项目 `v3ray-app-list` → Overview → Integrations → API keys 里创建，Scope 至少要覆盖建库/表/列/索引与建桶（`databases.read`、`databases.write`、`buckets.read`、`buckets.write`）。缺 scope 时服务端会直接回 `missing scopes (["..."])`，照报错补即可。

GitHub Actions 入口：Actions → **Provision Appwrite backup-share** → Run workflow（可选 `dry_run: true` 只看请求）。`dry_run` 不需要 secret，可以先空跑验证入口本身；真正建资源时仓库 secret `APPWRITE_API_KEY` 未配置会 `::error::` 并失败，不会静默成功。

## 3. 脚本做什么

顺序固定，每步都打印 `METHOD path -> status`：

1. `POST /tablesdb` — 建数据库 `backup-share`
2. `POST /tablesdb/backup-share/tables` — 建表 `shares`，表级权限 `read("any")` / `create("any")` / `delete("any")`，`rowSecurity=false`
3. 6 个列：`code`(string 6)、`fileId`(string 64)、`sha256`(string 64)、`deviceId`(string 64)、`size`(integer)、`expiresAt`(integer，epoch 毫秒)
4. 2 个 key 索引：`code`、`deviceId`
5. `POST /storage/buckets` — 建桶 `backup-share`，`fileSecurity=false`，权限同上三条（先 `GET` 探测：免费方案的桶限额会在重复创建时回 `403 additional_resource_not_allowed` 而不是 `409`）

细则：

- **幂等且不覆盖**：HTTP `409`（已存在）视为成功并打印 `skip`，所以脚本可以反复跑；但它**不会修改已存在资源的字段与权限**。要改权限/长度/大小上限，在 Console 改（或对已存在的表/桶发 `PATCH`/`PUT`），不要指望重跑脚本。数据库/表/列/索引/桶的「已存在」错误在服务端都是 409（`database_already_exists`、`resource_already_exists`、`index_already_exists`、`storage_bucket_already_exists`）。
- 其它非 2xx：打印状态码与响应体，抛错退出（非零），后续步骤不执行。
- **列是异步建的**：脚本在创建索引前轮询每个列到 `status=available`（最长 5 分钟），避免索引打到还在 `processing` 的列上。列进入 `failed`/`stuck` 会直接报错并把 `error` 打出来。
- 结束前跑自检（见第 6 节）。

## 4. 不想用脚本：Console 等价三步

1. **数据库**：复用已有的 `app-list`（免费方案不允许第二个数据库；除非升级方案，否则不要新建）。
2. **表 + 列 + 索引**：进入 `app-list` → Create table，Table ID 填 `backup-shares`；Table settings 里把权限勾成 Any 的 Create / Read / Delete（`rowSecurity` 关闭）。然后按第 5 节的表加 5 个列、2 个 key 索引。
3. **桶**：Console → Storage → Create bucket，Bucket ID 填 `backup-share`，File security 关闭，权限同样给 Any 的 Create / Read / Delete。

顺序不能变：表在库里、索引在表的列已 available 之后、桶独立但与表同名不冲突（分别属于两个服务）。

## 5. 字段 / 索引 / 权限

表 `shares`：

| 列 | 类型 | 长度/范围 | 必填 | 说明 |
|---|---|---|---|---|
| `code` | string | 6 | 否 | 6 位分享码，接收端靠它取备份 |
| `fileId` | string | 64 | 否 | 桶内文件 ID |
| `sha256` | string | 64 | 否 | 备份文件校验和 |
| `size` | integer | 0 … 2147483647 | 否 | 文件字节数 |
| `expiresAt` | integer | 0 … 9007199254740991 | 否 | 过期时刻（epoch 毫秒）；0 表示不过期，客户端按它拒收过期分享码并清理自己的旧行 |
| `deviceId` | string | 64 | 否 | 上传设备标识，用来列「我的分享」 |

列一律 `required=false`：行由匿名客户端写入，缺列不该让写入直接 422。

索引（type 均为 `key`，`ASC`）：`code`、`deviceId`。

权限（表与桶相同）：`read("any")`、`create("any")`、`delete("any")`。 `rowSecurity` 与 `fileSecurity` 都关闭，权限只在表/桶这一层判定。

桶 `backup-share`：`fileSecurity=false`，权限同上。`maximumFileSize` 未设置时沿用 Appwrite 默认值；如果备份文件可能超过默认上限，用 `-MaximumFileSize <字节>` 重跑脚本，或在 Console 里改。

## 6. 如何验证配置生效

两条匿名请求（带 `X-Appwrite-Project` 头，不带 key），期望：

```powershell
# 1) 表可匿名读：期望 200，body 形如 {"total":0,"rows":[]}
curl.exe -s -o NUL -w '%{http_code}\n' -H 'X-Appwrite-Project: v3ray-app-list' `
  https://sgp.cloud.appwrite.io/v1/tablesdb/backup-share/tables/shares/rows

# 2) 桶元数据匿名读：期望 401（正常，桶元数据需要 API key scope）
curl.exe -s -o NUL -w '%{http_code}\n' -H 'X-Appwrite-Project: v3ray-app-list' `
  https://sgp.cloud.appwrite.io/v1/storage/buckets/backup-share
```

配置之前这两条的实际返回（2026-12-16 实测）：

- `.../tables/shares/rows` → `404 {"type":"database_not_found","message":"Database with the requested ID 'backup-share' could not be found."}`
- `.../storage/buckets/backup-share` → `401 {"type":"general_unauthorized_scope","message":"User (role: guests) missing scopes ([\"buckets.read\"])"}`

桶那条在配置完成前后都是 401（匿名本来就没有 `buckets.read`），**它不能用来判断桶建好没建好**。判断桶是否建好要用带 key 的请求：

```powershell
curl.exe -s -H 'X-Appwrite-Project: v3ray-app-list' -H "X-Appwrite-Key: $env:APPWRITE_API_KEY" `
  https://sgp.cloud.appwrite.io/v1/storage/buckets/backup-share
# 期望 200，且 fileSecurity=false，permissions 含 read("any")/create("any")/delete("any")
```

脚本结束时的自检就是这三条，其中匿名 rows 会重试到 200（最长 30 秒）；仍是 200 以外的状态码则以非零退出，避免「跑绿了但配置没生效」。

## 7. 排查

| 现象 | 原因 | 处理 |
|---|---|---|
| `401 general_unauthorized_scope`（带 key） | API key 缺 scope | 按报错里 `missing scopes` 补 |
| `404 database_not_found` | 数据库没建 | 重跑脚本或 Console 建 |
| 索引创建报列未就绪 | 列还在 `processing` | 脚本已内置等待；手动操作时等列变 available |
| 匿名读 rows 仍 404 | 表级权限没给 Any read | 检查表 permissions |
| 上传 413 | 超过桶的文件大小上限 | 加大 `maximumFileSize` |
| 桶 GET 匿名仍 401 | 预期行为 | 用带 key 的 GET 判断 |

## 8. API 依据

核对方式：Appwrite 官方仓库的 1.7.x 分支 OpenAPI（`app/config/specs/open-api3-latest-server.json`，`info.version` = 1.7.4）+ 官方 Node SDK `src/services/tables-db.ts`、`src/services/storage.ts`、`src/permission.ts`、`src/enums/tables-db-index-type.ts`（`appwrite/sdk-for-node`，v33.0.0）+ 线上端点实测。

| 操作 | 方法与路径 | 请求体字段 | 依据 |
|---|---|---|---|
| 建数据库 | `POST /v1/tablesdb` | `databaseId`, `name`（可选 `enabled`/`description`） | SDK `TablesDB.create({databaseId,name})` |
| 建表 | `POST /v1/tablesdb/{databaseId}/tables` | `tableId`, `name`, `permissions`, `rowSecurity`, `enabled`（可选 `columns`/`indexes`/`description`） | SDK `TablesDB.createTable` |
| 建 string 列 | `POST /v1/tablesdb/{databaseId}/tables/{tableId}/columns/string` | `key`, `size`, `required`, `default`, `array`, `encrypt`, `description` | SDK `TablesDB.createStringColumn` |
| 建 integer 列 | `POST /v1/tablesdb/{databaseId}/tables/{tableId}/columns/integer` | `key`, `required`, `min`, `max`, `default`, `array`, `description` | SDK `TablesDB.createIntegerColumn` |
| 建索引 | `POST /v1/tablesdb/{databaseId}/tables/{tableId}/indexes` | `key`, `type`(`key`/`fulltext`/`unique`/`spatial`/`trigram`), `columns`, `orders`, `lengths`, `description` | SDK `TablesDB.createIndex` + `TablesDBIndexType` |
| 查列状态 | `GET /v1/tablesdb/{databaseId}/tables/{tableId}/columns/{key}` | — ，响应 `status` ∈ `available`/`processing`/`failed`/`stuck`/`deleting` | SDK `ColumnStatus` |
| 建桶 | `POST /v1/storage/buckets` | `bucketId`, `name`, `permissions`, `fileSecurity`, `enabled`, `maximumFileSize`, `allowedFileExtensions`, `compression`, `encryption`, `antivirus`, `transformations`, `description` | SDK `Storage.createBucket`；1.7.4 OpenAPI `storageCreateBucket` |
| 权限字符串 | — | `read("any")` / `create("any")` / `update("any")` / `delete("any")` / `write("any")`，匿名角色常量是 `any` | SDK `Permission.*`、`Role.any()` |

文档参考：[TablesDB（REST 参考）](https://appwrite.io/docs/references/cloud/server-rest/tablesdb)、[Storage（REST 参考）](https://appwrite.io/docs/references/cloud/server-rest/storage)、[Permissions](https://appwrite.io/docs/permissions)。

需要说明的三点，避免后来的人按错版本查文档：

1. **任务背景里的「1.7.x」与服务端实际版本不一致**。线上 `GET /v1/health/version` 返回 `{"version":"2.8.0"}`，1.7.4 的 OpenAPI 里**完全没有 `tablesdb` 路径**（`grep -c tablesdb` = 0，只有 `POST /v1/databases` + `/collections` 这套旧接口）。上表的路径与字段是按官方 SDK v33（`X-Appwrite-Response-Format: 2.7.2`）核对、并对线上端点实测过的。
2. **TablesDB 是从哪个版本开始出现的：未确认**。仓库 `1.8.x`/`1.9.x` 分支里 `app/config/specs/` 目录已不存在（无法用同样方法比对），所以没写死引入版本。
3. **`X-Appwrite-Response-Format` 头**：脚本不发送，用服务端默认响应格式；SDK 33 发送的是 `2.7.2`。如果将来响应字段改名导致解析失败，这是第一个要检查的地方。

其他未确认项：

- API key 的 scope 名称在新版本里是否拆分（1.7 的 `collections.write`/`attributes.write`/`indexes.write` 在 2.x 是否被并入 `databases.write`）——**未确认**；脚本依赖服务端回显的 `missing scopes`，不在脚本里写死 scope 名。
- 表 `shares` 各列的 `required` 取 `false` 是本次的决定（客户端每次都会写全字段，但没必要用必填去卡匿名写入），不是文档要求。
