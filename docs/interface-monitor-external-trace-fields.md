# 工作流和下游服务链路日志埋点字段

适用于工作流运行器和下游服务。列名和类型按 ClickHouse 部署表编写，完整写入样例见 [SQL 脚本](../database/clickhouse-monitor-external-trace.sql)。`WORKFLOW`、`SERVICE`、`DOWNSTREAM` 和对应的 Kafka 事件类型是本方案约定，需随采集映射一起发布。历史数据中的 `UPSTREAM` 只作为兼容值读取，并在接口和详情响应中归一为 `DOWNSTREAM`。

## ID 与传播规则

| 标识 | 谁生成 | 传播与写入规则 | 样例 |
| --- | --- | --- | --- |
| `traceId` | 上游追踪入口 | 继承已有值。同一个 Trace 可以包含多次客户级执行。 | `demo-trace-01` |
| `batchId` | 客户级执行发起方 | 第一次调用前生成，同一次执行的工作流、引擎和服务共用。通过内部 HTTP 调用或任务元数据透传。 | `demo-batch-101` |
| `attemptId` | 当前节点执行方 | 标识一次实际执行。开始事件、结束事件和两个方向的正文共用。业务重试生成新值。引擎内部接口用现有 `executionId` 作为节点 ID。 | `demo-wf-attempt-01` |
| `parentAttemptId` | 直接调用方 | 调用下游或提交任务时，填写当前调用方自己的 `attemptId`。下游把该值记在自身开始和结束事件上。无上游的入口填 `null`。技能方案入口填对应名单调用 ID，允许跨 batch。 | `demo-wf-attempt-01` |
| `eventId` | 事件发布方 | 每条开始或结束事件单独生成。消息重发沿用原值及原发生时间。 | `demo-wf-start` |

HTTP 调用和异步任务传递 `traceId`、`batchId` 和 `parentAttemptId`。下游拿到的是自己的直接父节点 ID，并生成自己的 `attemptId`。同一 `batchId` 内的节点 ID 必须唯一。无父节点的旧事件保留平铺展示。父事件晚到时，子节点先展示为待关联，父事件到达后按 ID 归位。

调用引擎的 `POST /api/engine/v1/rule-data/batch-query` 或 `POST /api/engine/v1/rule-data/batch-query/details` 时，可分别传入 `X-Trace-Id`、`X-Batch-Id` 和 `X-Attempt-Id`。引擎逐项判断请求头是否为空白，非空白的值原样采用。请求头缺失、为空字符串或仅含空白字符时使用默认值，`traceId` 依次取活跃 Span 的 Trace ID、MDC 的 `traceId` 或新生成的 ID，`batchId` 由引擎生成，`parentAttemptId` 为 null。`X-Attempt-Id` 是调用方当前节点 ID，用作批量接口的 `parentAttemptId`。入站 `X-Parent-Attempt-Id` 表示调用方的父节点，批量接口入口忽略该头。每次批量 HTTP 请求的 `attemptId` 均由引擎生成。

引擎在批量执行中实际发出目标接口 HTTP 请求时自动携带以下请求头，无需配置目标主机名单。重试生成新的 `X-Attempt-Id`，其余三个值沿用。

| 出站请求头 | 来源 | 样例 |
| --- | --- | --- |
| `X-Trace-Id` | 当前链路的 `traceId` | `demo-trace-01` |
| `X-Batch-Id` | 当前执行所属的 `batchId` | `demo-batch-101` |
| `X-Attempt-Id` | 本次下游 HTTP 请求的尝试 ID | `demo-downstream-02` |
| `X-Parent-Attempt-Id` | 所属内部接口的 `executionId` | `demo-exec-02` |

```text
demo-batch-101
└─ 入口工作流  demo-wf-attempt-01
   ├─ 批量 HTTP #1  demo-http-attempt-01
   └─ 子工作流  demo-wf-child-01
      ├─ 风险服务  demo-svc-attempt-01
      └─ 批量 HTTP #2  demo-http-attempt-02
         └─ 配置接口执行  demo-exec-02
            └─ 下游请求  demo-downstream-02
```

## 阶段事件 `interface_monitor_event`

每次调用通常写两条，开始时写 `START`，结束时写 `FINISH`。类型为部署表列类型，应用侧约束见「填写规则」。

| 列 | ClickHouse 类型 | 取值或枚举 | 填写规则 | 样例 |
| --- | --- | --- | --- | --- |
| `event_id` | `String` | 唯一 ID | 必填。每个阶段一条，重发沿用。 | `demo-wf-start` |
| `schema_version` | `UInt16` | 采集契约版本 | 必填。按发布方与接收端约定的版本填写。 | `1` |
| `occurred_at` | `DateTime64(3, 'Asia/Shanghai')` | 北京时间，毫秒精度 | 必填。取本阶段实际发生时间。 | `2026-12-15 23:59:58.100` |
| `occurred_date` | `Date` | `yyyy-MM-dd` | 技能工作流 START、FINISH 均取 inTime 的北京时间日期，其他分阶段事件取 occurred_at 的北京时间日期。本地物化列由表生成。 | `2026-12-15` |
| `batch_id` | `String` | 执行发起方生成的 ID | 必填。同一次客户级执行的全部节点共用。 | `demo-batch-101` |
| `trace_id` | `Nullable(String)` | 上游 Trace ID | 本方案必填。继承上游上下文。 | `demo-trace-01` |
| `attempt_id` | `Nullable(String)` | 本次节点执行 ID | 工作流、下游服务和下游请求必填。`START`、`FINISH` 和正文行共用。引擎内部 `EXECUTION` 在详情统一映射 `execution_id` 为 `attemptId`。 | `demo-wf-attempt-01` |
| `parent_attempt_id` | `Nullable(String)` | 父节点的执行 ID | 新增列。子节点的开始、结束填同一个父 ID，入口工作流或旧数据可为 `NULL`。 | `demo-wf-child-01` |
| `task_type` | `LowCardinality(String)` | LIST、PLAN、MODULE、空字符串 | 名单工作流均写 LIST，个人报告非模块工作流均写 PLAN，模块写 MODULE，非工作流留空。任务类型值不区分大小写。 | PLAN |
| `tokens` | `Nullable(UInt64)` | 非负整数 | START 输入、FINISH 输出，未采集为空。 | 120 |
| `metric_scope` | `LowCardinality(String)` | `WORKFLOW`、`SERVICE`、`EXECUTION`、`DOWNSTREAM` | 分别表示工作流（含模块）、下游服务、配置接口执行和实际下游 HTTP 请求。历史行可能为 `UPSTREAM`，消费时按 `DOWNSTREAM` 处理。 | `WORKFLOW` |
| `event_phase` | `LowCardinality(String)` | `START`、`FINISH` | 必填。实际开始或执行终态。 | `START` |
| `started_at` | `DateTime64(3, 'Asia/Shanghai')` | 北京时间，毫秒精度 | 必填。同一次调用的开始、结束事件都填实际开始时间。 | `2026-12-15 23:59:58.100` |
| `outcome` | `LowCardinality(String)` | `SUCCESS`、`FAILURE`、`CANCELLED`、技能入口 `EMPTY`、`SKIPPED`、空字符串 | `START` 填空字符串，`FINISH` 填实际结果。 | `FAILURE` |
| `failure_kind` | `LowCardinality(String)` | 如 `BUSINESS`、`HTTP`、`TIMEOUT`、`NETWORK`、空字符串 | 失败时按实际分类填写，其余填空字符串。超时写 `FAILURE` 和 `TIMEOUT`。 | `TIMEOUT` |
| `elapsed_millis` | `Nullable(UInt64)` | 非负毫秒数 | `START` 填 `NULL`，`FINISH` 填执行端测得的耗时。 | `500` |
| `http_status` | `Nullable(UInt16)` | 实际收到的 HTTP 状态码 | 有 HTTP 响应时填写，其余填 `NULL`。HTTP 状态与业务结果分别记录。 | `200` |
| `error_code` | `Nullable(String)` | 实际错误码 | 可空。失败且有稳定错误码时填写。 | `TIMEOUT` |
| `error_message` | `Nullable(String)` | 脱敏后的错误摘要 | 可空。失败且有可记录的错误时填写。 | `服务处理超时` |
| `node_id` | `Nullable(String)` | 工作流定义 ID、模块编码或服务操作标识 | 外部节点必填。模块的工作流 ID 取 metadataKey，模块 ID 取请求体 moduleConfig.agentId，Flink 按 `${工作流ID}_${请求体中的模块ID}` 拼接，监控使用完整值。 | `wf-customer-review`、`wf-customer-review_PROFILE`、`risk-service.check` |
| `node_name` | `Nullable(String)` | 工作流、模块或服务操作名称 | 可空，记录执行当时的名称。模块直接使用埋点名称，不查询工作流配置。 | `客户核验工作流`、`客户画像`、`风险服务检查` |
| `interface_id` | `String` | 外部节点填空字符串 | 现有引擎配置接口字段。 | `''` |
| `execution_id` | `String` | 外部节点填空字符串 | 现有引擎批内共享接口执行字段。 | `''` |
| `cache_result` | `LowCardinality(String)` | 工作流 FINISH 的 cacheHit 为 true 填 HIT，false 填 MISS，其他值及 START 填空字符串 | 与接口缓存按 scope 隔离。 | `''` |
| `agent_id` | `String` | 专家 ID 或空字符串 | 能从上下文取得时填写，未知时填空字符串。 | `''` |
| `agent_version` | `Nullable(String)` | 专家版本 | 技能工作流 START 和 FINISH 均写入，取 input.agentVersion，空白时取第二节点输出的 agentVersion，未取得时填 `NULL`。 | `NULL` |
| `bbk_id` | `Nullable(String)` | 分行标识 | 未取得时填 `NULL`。 | `NULL` |
| `source` | `String` | 运行环境，DEBUG 为调试，PROD 或空串为正式 | 技能工作流在请求体和第二节点均无有效值时写 PROD，其他事件可保留空串。START、FINISH 使用同一环境。 | `PROD` |

## 批量 HTTP 事件 `interface_monitor_batch_event`

| 新增列 | ClickHouse 类型 | 填写规则 | 样例 |
| --- | --- | --- | --- |
| `attempt_id` | `Nullable(String)` | 每个批量 HTTP 请求在引擎入口生成独立 ID，`BATCH_STARTED`、`BATCH_FINISHED` 共用。规则失败事件也携带这个 ID，供当次请求分组。旧事件可空。 | `demo-http-attempt-02` |
| `parent_attempt_id` | `Nullable(String)` | 直接发起这次批量 HTTP 请求的节点 ID，从调用上下文读取。直接进入引擎或旧事件可空。 | `demo-wf-child-01` |

同一 `batchId` 可以有多个批量 HTTP 请求。报表按 `attemptId` 配对各自的开始、结束和规则失败。引擎内部接口执行的父 ID 填所属 HTTP 请求的 `attemptId`，下游请求的父 ID 填所属内部接口的 `executionId`。缓存仍按对应内部接口执行展示。

## 正文快照 `interface_monitor_payload`

请求和响应各占一行。通过 `batch_date + batch_id + node_kind + attempt_id` 定位快照，`direction` 区分请求和响应。父节点关系来自事件表，正文表沿用现有字段。新 HTTP 快照的 `attempt_id` 使用本次独立 HTTP 调用 ID，历史 HTTP 快照继续用 `batch_id`。

| 列 | ClickHouse 类型 | 取值或枚举 | 填写规则 | 样例 |
| --- | --- | --- | --- | --- |
| `batch_date` | `Date` | `yyyy-MM-dd` | 必填。外部节点取本次调用的北京时间开始日。新 HTTP 及其下游请求取所属 HTTP 请求开始日。跨日响应与请求填同一天。 | `2026-12-15` |
| `batch_id` | `String` | 执行发起方生成的 ID | 必填。与阶段事件一致。 | `demo-batch-101` |
| `trace_id` | `Nullable(String)` | 上游 Trace ID | 本方案必填。与阶段事件一致。 | `demo-trace-01` |
| `node_kind` | `LowCardinality(String)` | `HTTP`、`DOWNSTREAM`、`UPSTREAM`、`WORKFLOW`、`SERVICE` | 必填。与对应事件的作用域一致。`UPSTREAM` 仅用于历史正文，查询新口径时传 `DOWNSTREAM`。 | `WORKFLOW` |
| `node_id` | `String` | 工作流定义 ID、模块编码或服务操作标识 | 必填。与阶段事件一致。 | `wf-customer-review` |
| `attempt_id` | `String` | 本次调用 ID | 必填。请求、响应和阶段事件取同一个值。 | `demo-wf-attempt-01` |
| `execution_id` | `Nullable(String)` | 外部节点填 `NULL` | 现有引擎共享接口执行字段。 | `NULL` |
| `direction` | `LowCardinality(String)` | `REQUEST`、`RESPONSE` | 必填。分别表示请求、响应。 | `RESPONSE` |
| `occurred_at` | `DateTime64(3, 'Asia/Shanghai')` | 北京时间，毫秒精度 | 必填。取该正文实际采集时间。 | `2026-12-16 00:00:00.100` |
| `body` | `Nullable(String)` | UTF-8 文本、空字符串或 `NULL` | 已采集时写脱敏文本。空正文填空字符串，正文不可用时填 `NULL`。 | `{"ok":true}` |
| `body_status` | `LowCardinality(String)` | `CAPTURED`、`EMPTY`、`NOT_RECEIVED`、`NOT_CAPTURED`、`INCOMPLETE` | 必填。各状态的正文填写规则见下表。 | `CAPTURED` |
| `content_type` | `Nullable(String)` | 媒体类型，可含字符集 | 已知时填写。 | `application/json` |
| `byte_count` | `Nullable(UInt64)` | 非负字节数或 `NULL` | `CAPTURED` 填实际入库的 UTF-8 字节数。`EMPTY` 填 `0`。正文不可用时填已知原始字节数，未知填 `NULL`。 | `11` |
| `request_url` | `Nullable(String)` | 脱敏后的实际请求地址 | 仅在请求行且有 HTTP 地址时填写。 | `https://service.example/check` |
| `request_headers` | `Nullable(String)` | 多值请求头的 JSON 文本 | 仅在请求行且有可采集的头部时填写。 | `{"Content-Type":["application/json"]}` |
| `response_headers` | `Nullable(String)` | 多值响应头的 JSON 文本 | 仅在响应行且有可采集的头部时填写。 | `{"Content-Type":["application/json"]}` |

| `body_status` | 含义 | `body` 样例 | `byte_count` 样例 |
| --- | --- | --- | --- |
| `CAPTURED` | 完整正文已采集 | `{"ok":true}` | `11` |
| `EMPTY` | 已确认正文为空 | `''` | `0` |
| `NOT_RECEIVED` | 未收到响应正文，例如明确超时 | `NULL` | `NULL` |
| `NOT_CAPTURED` | 该方向未采集正文 | `NULL` | `NULL` |
| `INCOMPLETE` | 正文读取或采集不完整 | `NULL` | 已知原始字节数或 `NULL` |

## Kafka 写入对应关系

| 消息 `eventType` | 写入表 | 阶段或快照类型 |
| --- | --- | --- |
| `WORKFLOW_STARTED` | `interface_monitor_event` 和 `interface_monitor_payload` | `WORKFLOW` / `START`，同时写 `REQUEST` 快照 |
| `WORKFLOW_FINISHED` | `interface_monitor_event` | `WORKFLOW` / `FINISH` |
| `SERVICE_STARTED` | `interface_monitor_event` 和 `interface_monitor_payload` | `SERVICE` / `START`，同时写 `REQUEST` 快照 |
| `SERVICE_FINISHED` | `interface_monitor_event` | `SERVICE` / `FINISH` |
| `BATCH_STARTED`、`BATCH_FINISHED` | `interface_monitor_batch_event` | 同一次批量 HTTP 调用共用 `attemptId` 和 `parentAttemptId` |
| `PAYLOAD` | `interface_monitor_payload` | 下游节点的 `RESPONSE` 快照，`bodyFormat=TEXT`，`nodeKind=DOWNSTREAM`、`WORKFLOW` 或 `SERVICE` |

Kafka 消息使用现有驼峰命名，例如 `batchId`、`traceId`、`attemptId`。详情查询以 `batch_id` 关联节点，并校验 `trace_id`。`interface_monitor_batch_event` 的批次入口和终态继续由引擎写入，工作流和服务埋点写上述两张表即可。

## Kafka 消息格式和示例

| 项目 | 格式 |
| --- | --- |
| Topic | 沿用环境配置 `app.interface-monitor.kafka.topic`。 |
| Key | 字符串，取 `batchId`，例如 `demo-batch-101`。同一批次的阶段事件和正文消息使用相同的 Key。 |
| Value | UTF-8 JSON 对象，字段平铺。`START` 携带请求正文，`FINISH` 记录结果，响应正文使用 `PAYLOAD`。 |
| 时间 | `occurredAt`、`startedAt` 用北京时间字符串 `yyyy-MM-dd HH:mm:ss.SSS`。外部节点 `batchDate` 用 `yyyy-MM-dd`，取本次调用开始日。 |

工作流和服务共用字段结构。外部节点每次开始只发送一条消息，阶段信息和请求正文一起发送。Flink 由 `eventType` 推导请求快照的 `node_kind`，`direction` 固定为 `REQUEST`。独立的外部 `PAYLOAD` 消息用于响应，显式填写 `nodeKind` 和 `direction=RESPONSE`。

| 消息 | 工作流 | 服务 |
| --- | --- | --- |
| 开始事件 `eventType` | `WORKFLOW_STARTED` | `SERVICE_STARTED` |
| 结束事件 `eventType` | `WORKFLOW_FINISHED` | `SERVICE_FINISHED` |
| 响应正文 `nodeKind` | `WORKFLOW` | `SERVICE` |
| `nodeId` | 工作流定义 ID，例如 `wf-customer-review` | 服务操作标识，例如 `risk-service.check` |

外部节点阶段消息必填 `eventType`、`schemaVersion`、`eventId`、`batchId`、`traceId`、`attemptId`、`nodeId`、`occurredAt`、`startedAt`。有父节点时附带 `parentAttemptId`。`FINISH` 另填 `outcome`、`elapsedMillis`，按实际情况附带失败分类、错误或 HTTP 状态。分阶段采集从 `eventType` 映射 `metric_scope`、`event_phase`，从 `occurredAt` 取得 `occurred_date`。技能工作流完成消息单独按开始日归档。外部节点未上报的 `interfaceId`、`executionId`、`cacheResult`、`agentId` 写库时补空字符串，分阶段采集未上报的 `source` 补空字符串。技能工作流完成日志的两个来源均为空时写 PROD。

`START` 还需填写 `batchDate`、`bodyFormat=TEXT`、`bodyStatus` 和对应的正文及元数据字段。未采集请求正文时仍发送开始消息，填 `bodyStatus=NOT_CAPTURED`、`body=null`，字节数未知时填 `null`。

**共用的开始消息（含请求正文）**

以下统一用服务类型演示。工作流使用同一组字段，按上表替换阶段的 `eventType`、响应快照的 `nodeKind`，并填写工作流自己的节点 ID 和名称。两种节点的成功与失败填写规则一致。

```json
{
  "eventType": "SERVICE_STARTED",
  "schemaVersion": 1,
  "eventId": "demo-start-01",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "attemptId": "demo-attempt-01",
  "parentAttemptId": "demo-wf-child-01",
  "nodeId": "risk-service.check",
  "nodeName": "风险服务检查",
  "occurredAt": "2026-12-16 00:00:01.000",
  "startedAt": "2026-12-16 00:00:01.000",
  "batchDate": "2026-12-16",
  "bodyFormat": "TEXT",
  "bodyStatus": "CAPTURED",
  "contentType": "application/json",
  "byteCount": 2,
  "body": "{}",
  "requestUrl": "https://service.example/check",
  "requestHeaders": "{\"Accept\":[\"application/json\"],\"Content-Type\":[\"application/json\"]}"
}
```

**正常响应**

调用成功并采集到正文。`FINISH` 写 `outcome=SUCCESS`，响应 `PAYLOAD` 写 `bodyStatus=CAPTURED`。

```json
{
  "eventType": "SERVICE_FINISHED",
  "schemaVersion": 1,
  "eventId": "demo-finish-01",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "attemptId": "demo-attempt-01",
  "parentAttemptId": "demo-wf-child-01",
  "nodeId": "risk-service.check",
  "nodeName": "风险服务检查",
  "occurredAt": "2026-12-16 00:00:01.250",
  "startedAt": "2026-12-16 00:00:01.000",
  "outcome": "SUCCESS",
  "elapsedMillis": 250,
  "httpStatus": 200
}
```

```json
{
  "eventType": "PAYLOAD",
  "bodyFormat": "TEXT",
  "batchDate": "2026-12-16",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "nodeKind": "SERVICE",
  "nodeId": "risk-service.check",
  "attemptId": "demo-attempt-01",
  "direction": "RESPONSE",
  "occurredAt": "2026-12-16 00:00:01.250",
  "bodyStatus": "CAPTURED",
  "contentType": "application/json",
  "byteCount": 11,
  "body": "{\"ok\":true}",
  "responseHeaders": "{\"Content-Type\":[\"application/json\"],\"Cache-Control\":[\"no-store\"]}"
}
```

**异常响应**

下面演示另一次调用返回 HTTP 500 并带错误正文。它的开始消息沿用共用格式，使用本次调用的 `attemptId`。`FINISH` 写 `outcome=FAILURE`，响应正文已采集时仍写 `bodyStatus=CAPTURED`。

```json
{
  "eventType": "SERVICE_FINISHED",
  "schemaVersion": 1,
  "eventId": "demo-finish-02",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "attemptId": "demo-attempt-02",
  "parentAttemptId": "demo-wf-child-01",
  "nodeId": "risk-service.check",
  "nodeName": "风险服务检查",
  "occurredAt": "2026-12-16 00:00:02.250",
  "startedAt": "2026-12-16 00:00:02.000",
  "outcome": "FAILURE",
  "elapsedMillis": 250,
  "httpStatus": 500,
  "failureKind": "HTTP",
  "errorCode": "INTERNAL_ERROR",
  "errorMessage": "服务内部错误"
}
```

```json
{
  "eventType": "PAYLOAD",
  "bodyFormat": "TEXT",
  "batchDate": "2026-12-16",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "nodeKind": "SERVICE",
  "nodeId": "risk-service.check",
  "attemptId": "demo-attempt-02",
  "direction": "RESPONSE",
  "occurredAt": "2026-12-16 00:00:02.250",
  "bodyStatus": "CAPTURED",
  "contentType": "application/json",
  "byteCount": 25,
  "body": "{\"code\":\"INTERNAL_ERROR\"}",
  "responseHeaders": "{\"Content-Type\":[\"application/json\"]}"
}
```

若超时且未收到响应，`FINISH` 填 `outcome=FAILURE`、`failureKind=TIMEOUT`，省略 `httpStatus`。记录响应快照时填 `bodyStatus=NOT_RECEIVED`、`body=null`，字节数未知时填 `null`。

同一次调用的请求和响应共用 `batchDate` 和节点标识。`body`、`requestHeaders`、`responseHeaders` 有值时是字符串，内部的 JSON 按字符串编码。`byteCount` 按正文的 UTF-8 字节数填写。

**子工作流调用批量 HTTP 接口**

子工作流调用引擎时传 `X-Batch-Id: demo-batch-101`、`X-Trace-Id: demo-trace-01`、`X-Attempt-Id: demo-wf-child-01`。如同时传入 `X-Parent-Attempt-Id: demo-wf-attempt-01`，批量 HTTP 事件的父 ID 仍为 `demo-wf-child-01`。引擎为这次 HTTP 调用生成自己的 `attemptId`，该批次中另一条 HTTP 调用使用不同的 ID。

```json
{
  "eventType": "BATCH_STARTED",
  "schemaVersion": 2,
  "eventId": "demo-http-02-start",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "attemptId": "demo-http-attempt-02",
  "parentAttemptId": "demo-wf-child-01",
  "occurredAt": "2026-12-16 00:00:00.420",
  "entrypoint": "/batch-query"
}
```

```json
{
  "eventType": "BATCH_FINISHED",
  "schemaVersion": 2,
  "eventId": "demo-http-02-finish",
  "batchId": "demo-batch-101",
  "traceId": "demo-trace-01",
  "attemptId": "demo-http-attempt-02",
  "parentAttemptId": "demo-wf-child-01",
  "occurredAt": "2026-12-16 00:00:00.780",
  "entrypoint": "/batch-query",
  "outcome": "SUCCESS",
  "elapsedMillis": 360,
  "latencyScope": "HTTP",
  "httpStatus": 200
}
```

该请求的规则失败事件沿用上述两个 ID。引擎发布 HTTP 请求和响应快照时使用 `nodeKind=HTTP`、`attemptId=demo-http-attempt-02`、`batchDate=2026-12-16`。历史快照保持原来的批次 ID 定位方式。

## 实施步骤与责任方

这里的**本服务**指现有接口链路功能，包括接口引擎、`zhituo` 查询后端、`RmReport` 页面及其监控采集链路。**外部服务**指专家技能发起方、工作流平台和接入的业务服务。每一步按实际执行方标注。

| 顺序 | 责任方 | 要做什么 | 验收 |
| --- | --- | --- | --- |
| 1 | **外部服务 · 专家技能发起方** | 在第一次调用前为每次客户级执行生成 `batchId`，继承 `traceId`。HTTP 调用、任务和回调都传这两个 ID。没有客户字段时仍按独立执行分配。如果目前一次引擎请求混合多个客户，先确认并按客户级执行拆批。 | 同一 `traceId` 下的两次独立执行有两个 `batchId`，最早的工作流已带自己的 `batchId`。 |
| 2 | **本服务 · 接口引擎** | 接收调用方传入的 `X-Batch-Id`、`X-Trace-Id`、`X-Attempt-Id`，用调用方的 `X-Attempt-Id` 作为父 ID，为每次批量 HTTP 请求生成独立 `attemptId`。在 HTTP 生命周期、规则失败和快照上使用该 ID。给内部接口和上游尝试写各自的父 ID，调用下游时传播当前调用者 ID。 | 同一 `batchId` 下两个 HTTP 请求能独立关联事件、内部执行和正文。 |
| 3 | **本服务 · 监控采集** | 执行 [SQL 脚本](../database/clickhouse-monitor-external-trace.sql) 第 1 节。事件表及 `_all` 表新增 `parent_attempt_id`，批次事件表及 `_all` 表新增 `attempt_id`、`parent_attempt_id`。同步 Flink 源表和两个事件 Sink。 | 父 ID 正确落库。新批量 HTTP 请求各自独立计算开始和终态。 |
| 4 | **外部服务 · 工作流平台、业务服务** | 每次执行生成 `attemptId`，继承传入的 `parentAttemptId`。`START` 带请求，`FINISH` 携带同一对 ID，响应 `PAYLOAD` 保持现有格式。调用下游时把自身 `attemptId` 作为下游的 `parentAttemptId`。异步任务从元数据恢复。 | 子工作流、外部服务及其调用都能找到直接父节点。重试产生新的当前 ID，父 ID 沿用。 |
| 5 | **本服务 · `zhituo` 查询后端** | 按批次返回各节点的 `attemptId`、`parentAttemptId` 和快照日期。用 HTTP 调用 ID 配对 HTTP 起止及规则事件，放行新 HTTP 调用 ID 查询正文，兼容历史请求。实施时同步更新 [接口文档](interface-monitor-api.md)。 | 同批多次 HTTP 调用的终态、内部接口和正文不会互串。 |
| 6 | **本服务 · `RmReport` 页面** | 用 `parentAttemptId` 组装可展开的调用树，并将同级节点按开始时间排列。复用现有输入输出面板。 | 能展开入口工作流、子工作流、批量 HTTP、内部接口、缓存和上游重试。 |

步骤 3 的库表和消费链路先上线，再开启步骤 4 的外部消息发送。步骤 1、2 若分开发版，应在发起方开始传新 ID 前先完成引擎兼容。

### 本服务 · Flink 源表与 Sink

- Kafka 源表 `A` 补可空 `STRING` 字段 `nodeId`、`nodeName`、`parentAttemptId`，沿用已有 `attemptId`。旧消息缺少新增字段时应允许解码并写 `NULL`。
- 事件 Sink 增加 `node_id`、`node_name`、`parent_attempt_id`。批次事件 Sink 增加 `attempt_id`、`parent_attempt_id`。以上新增字段均为可空 `STRING`，同步实际作业的列映射和顺序。`occurred_date` 沿用既有日期映射，本地若为物化列则由表生成。
- 以下 SQL 替换 `interface_monitor_kafka_to_clickhouse.sql` 中写入 `interface_monitor_event` 的 `SELECT`。`BATCH_RECEIVED` 映射沿用现有逻辑。

```sql
SELECT
    a.eventId AS event_id,
    a.schemaVersion AS schema_version,
    a.occurredAt AS occurred_at,
    a.batchId AS batch_id,
    a.traceId AS trace_id,
    COALESCE(a.executionId, '') AS execution_id,
    a.attemptId AS attempt_id,
    COALESCE(a.interfaceId, '') AS interface_id,
    COALESCE(a.agentId, '') AS agent_id,
    a.agentVersion AS agent_version,
    a.bbkId AS bbk_id,
    COALESCE(a.`source`, '') AS `source`,
    CASE
        WHEN a.eventType IN ('EXECUTION_STARTED', 'EXECUTION_FINISHED') THEN 'EXECUTION'
        WHEN a.eventType IN ('DOWNSTREAM_STARTED', 'DOWNSTREAM_FINISHED') THEN 'DOWNSTREAM'
        WHEN a.eventType IN ('WORKFLOW_STARTED', 'WORKFLOW_FINISHED') THEN 'WORKFLOW'
        WHEN a.eventType IN ('SERVICE_STARTED', 'SERVICE_FINISHED') THEN 'SERVICE'
    END AS metric_scope,
    CASE
        WHEN a.eventType IN ('EXECUTION_STARTED', 'DOWNSTREAM_STARTED', 'WORKFLOW_STARTED', 'SERVICE_STARTED')
            THEN 'START'
        ELSE 'FINISH'
    END AS event_phase,
    a.startedAt AS started_at,
    COALESCE(a.outcome, '') AS outcome,
    COALESCE(a.failureKind, '') AS failure_kind,
    a.elapsedMillis AS elapsed_millis,
    COALESCE(a.cacheResult, '') AS cache_result,
    a.httpStatus AS http_status,
    a.errorCode AS error_code,
    a.errorMessage AS error_message,
    a.nodeId AS node_id,
    a.nodeName AS node_name,
    a.parentAttemptId AS parent_attempt_id
FROM A AS a
WHERE a.eventType IN (
    'EXECUTION_STARTED', 'EXECUTION_FINISHED',
    'DOWNSTREAM_STARTED', 'DOWNSTREAM_FINISHED',
    'WORKFLOW_STARTED', 'WORKFLOW_FINISHED',
    'SERVICE_STARTED', 'SERVICE_FINISHED'
);
```

同一文件里写入 `interface_monitor_batch_event` 的阶段 `SELECT` 也要追加两列，原有过滤条件及其他列保持现有映射：

```sql
    a.ruleId AS rule_id,
    a.queryIndex AS query_index,
    a.attemptId AS attempt_id,
    a.parentAttemptId AS parent_attempt_id
FROM A AS a
WHERE a.eventType IN ('BATCH_STARTED', 'BATCH_FINISHED', 'RULE_LOOKUP_FAILED', 'RULE_PARSE_FAILED');
```

用下面的 SQL 替换 `interface_monitor_payload_kafka_to_clickhouse.sql` 的正文映射。正文作业也要消费 `WORKFLOW_STARTED`、`SERVICE_STARTED`，以同一条开始消息写入 `REQUEST` 快照。Kafka 源表应能解析样例中的 `batchDate`、`bodyFormat`、`bodyStatus`、`contentType`、`byteCount`、`body`、`requestUrl`、`requestHeaders` 和 `responseHeaders`。外部独立 `PAYLOAD` 仅接受 `RESPONSE`，旧有 `HTTP`、`UPSTREAM` 正文继续沿用现有匹配规则；新下游正文使用 `DOWNSTREAM`。

```sql
SELECT
    CAST(a.batchDate AS DATE) AS batch_date,
    a.batchId AS batch_id,
    a.traceId AS trace_id,
    CASE a.eventType
        WHEN 'WORKFLOW_STARTED' THEN 'WORKFLOW'
        WHEN 'SERVICE_STARTED' THEN 'SERVICE'
        ELSE a.nodeKind
    END AS node_kind,
    a.nodeId AS node_id,
    a.attemptId AS attempt_id,
    a.executionId AS execution_id,
    CASE WHEN a.eventType IN ('WORKFLOW_STARTED', 'SERVICE_STARTED')
        THEN 'REQUEST' ELSE a.direction END AS direction,
    a.occurredAt AS occurred_at,
    a.`body` AS `body`,
    a.bodyStatus AS body_status,
    a.contentType AS content_type,
    a.byteCount AS byte_count,
    a.requestUrl AS request_url,
    a.requestHeaders AS request_headers,
    a.responseHeaders AS response_headers
FROM A AS a
WHERE a.bodyFormat = 'TEXT'
  AND (
      a.eventType IN ('WORKFLOW_STARTED', 'SERVICE_STARTED')
      OR (
          a.eventType = 'PAYLOAD'
          AND (COALESCE(a.nodeKind, '') NOT IN ('WORKFLOW', 'SERVICE') OR a.direction = 'RESPONSE')
      )
  );
```

直接读取事件表做接口统计或重算时，在原始事件过滤中加 `AND metric_scope IN ('EXECUTION', 'DOWNSTREAM', 'UPSTREAM')`，并将历史 `UPSTREAM` 归一为 `DOWNSTREAM`。批量 HTTP 统计中原来按 `batch_id` 配对或去重的逻辑须迁移到 `batch_id + attempt_id`，旧事件 `attempt_id` 为空时回退到 `batch_id`。上线同批多 HTTP 埋点前核对实时和离线统计。

### 本服务 · 查询后端与页面

| 位置 | 实施说明 |
| --- | --- |
| `MonitorTraceService`、`MonitorTraceMapper.xml` | 现有 `batchId + startedAt` 继续定位列表项，`startedAt` 取最早引擎入口。按同一 `batchId` 和匹配 `traceId` 归集该执行的外部节点和各批量 HTTP 调用。配对 HTTP 开始和结束时使用同一个 `attemptId`，列表原有 HTTP 耗时只取定位入口对应的调用。查询保留有上限的时间窗和日期分区。 |
| 详情接口 | 返回 `attemptId`、`parentAttemptId`、`nodeId`、`nodeName`、`snapshotDate`。内部接口的 `attemptId` 取 `executionId`。外部节点以该节点开始日读快照，HTTP 和其上游调用以所属 HTTP 请求开始日读快照。旧 HTTP 记录没有独立 `attemptId` 时，继续用批次开始日和批次 ID。 |
| 快照接口 | 复用 `batchDate + batchId + nodeKind + attemptId`。HTTP 允许使用详情返回的实际 HTTP 调用 ID，查询校验对应批次和调用的归属。旧 HTTP 仍支持 `attemptId=batchId`。 |
| `tracesApi.ts`、`TraceDrawer/timeline.ts`、`TraceDrawer/index.tsx` | 用 `attemptId` 合并同节点的开始、结束，用 `parentAttemptId` 组织嵌套关系。同层按实际开始时间排序，各层支持展开。父节点缺失或引用无效时保留节点可见，禁止按时间猜测父子关系。 |

| 页面字段 | 取值 |
| --- | --- |
| 节点类型、名称与顺序 | 事件的 `kind`、`nodeId`、`nodeName`。节点按开始时间排列，同一时间用稳定 ID 排序。 |
| 树层级 | 按 `parentAttemptId` 指向的 `attemptId` 挂载。需要依次展开祖先才能看到深层节点。 |
| 开始时间 | 优先取 `START.occurredAt`。如果先收到 `FINISH`，取该事件的 `startedAt`，详情接口需把 `started_at` 一并返回。 |
| 结束时间、耗时、状态与 HTTP 状态码 | 取 `FINISH.occurredAt`、`elapsedMillis`、`outcome` 和 `httpStatus`。未收到 HTTP 响应或节点无 HTTP 语义时，状态码显示为未采集。 |
| 请求体、请求头 | `direction=REQUEST` 快照的 `body`、`requestHeaders`。 |
| 响应体、响应头 | `direction=RESPONSE` 快照的 `body`、`responseHeaders`。已收到头部但正文未采集时，头部仍可独立展示。 |

本方案沿用现有批次列表入口。**如果要在列表看到工作流先失败、全程未调用引擎的执行**，外部发起方还需上报客户级执行入口。本服务需增加对应的批次阶段映射和列表识别规则，并区分执行入口与引擎 HTTP 入口。

### 联调验收

| 场景 | 验收结果 |
| --- | --- |
| 同一 Trace 下两次客户级执行 | 两个批次分别打开，各自只显示自己的工作流和服务。 |
| 同一批次两次批量 HTTP | 入口工作流与子工作流分别挂载自己的 HTTP 记录，HTTP 起止、内部执行、规则失败和快照各自独立。 |
| 父节点晚到或历史数据无父 ID | 子节点仍可查看，晚到父节点刷新后补齐层级，旧批次沿用时间线。 |
| 单条 `START` 携带请求正文 | 事件表有一条 `START`，快照表有一条 `REQUEST`，两行的 `batchId`、节点类型、`attemptId` 对应。 |
| 引擎前置工作流、引擎结束后异步回调 | 节点按发生时间出现在引擎节点前后。 |
| 先到终态、重复投递、同名服务重试 | 同一次尝试只展示一个节点，后续到达的开始事件补齐原节点，业务重试显示为独立尝试。 |
| 请求和响应跨午夜 | 快照按节点开始日期定位，能在一个节点打开请求和响应。 |
| 正常响应和 HTTP 500 均有正文 | 展开两个节点，核对请求头、响应头、请求体、响应体、开始时间、结束时间和 HTTP 状态码分别与消息一致。 |
| 旧 Kafka 消息和旧批次 | 原有类型、详情和快照可用，接口统计结果不混入外部事件。 |

技能单消息采集以[技能运行设计](skill-runtime.md)为准。按[技能运行埋点与统计规范](standards/skill-telemetry.md)，参与子任务计时的工作流、模块、服务及引擎事件均须传递 `traceId + agentId + batchId`。缺少 agentId 的事件仍可按技术链路规则展示，技能子任务计时一律排除。一次模块执行对应一次独立工作流调用，只写 MODULE 的 START 和 FINISH，保留该调用的 attempt_id 和实际 parent_attempt_id，不重复写 PLAN。不同模块可使用相同工作流定义，不共用调用 ID。
