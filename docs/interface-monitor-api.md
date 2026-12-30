# 接口调用监控 API

浏览器请求使用同源 `/zhituo/api/v1/interface-monitor`，报表代理移除 `/zhituo` 后转发到后端。请求和响应均为 JSON。成功响应使用智拓信封 `{"code":200,"message":"成功","data":...,"success":true}`，参数错误码为 `10000`，监控数据源错误码为 `10006`。

监控查询及离线重算对库中环境、节点与任务类型、事件阶段、执行结果、失败类型、缓存结果、耗时口径、正文方向与状态、统计行类型等枚举去除首尾空格，按大写值匹配。枚举结果按大写返回。例如 ` hit ` 计入缓存命中，` debug ` 按调试处理。请求参数校验和业务标识的匹配规则不变。已发布的离线指标在重新计算后反映新口径。

## 专家目录与名称来源

技能运行监控不再从 MySQL `operation_task` 查询专家名称、负责人或候选项。每个由前端触发且需要专家信息的后端请求，均实时调用一次且只调用一次业务配置服务 `GET /api/expert-tasks/all`，请求固定携带 HTTP Header `x-user-id: admin`，并在该请求内部复用返回目录完成筛选、名称和负责人映射；不跨请求缓存，不按专家逐条调用。无需专家信息的请求不调用该接口。配置接口名称仍从 `api_interface` 查询。

外部服务地址由 `app.monitor.expert-service-base-url` 配置。UAT 配置为 `https://business-configuration.paasuat.cmbchina.cn`，生产配置为 `https://business-configuration.paas.cmbchina.cn`，分别位于 `application-uat.yml` 和 `application-prod.yml`；也可用 `EXPERT_SERVICE_BASE_URL` 覆盖基础配置。内网接口不可达时，本地验证应将 `EXPERT_SERVICE_BASE_URL` 指向返回同一协议数据的本地 Mock 服务，不直接访问 UAT 或生产域名。

## POST /api/v1/interface-monitor/expert-catalog

页面加载专家检索目录。请求无业务参数，前端发送空对象 `{}`。后端为本次请求调用一次 `GET /api/expert-tasks/all`。目录保持原有排序：`PUBLISHED`、`UNPUBLISHED` 与 `PUBLISHING` 同组、`OFFLINEING`、`INACTIVE`，同组按 `taskId`、`agentId` 升序。前端按已上线、待上线、待下线、草稿、已下线分别展示这五种状态。

成功响应的 `data` 为数组，字段如下。

| 字段 | JSON 类型 | 必填 / 可空 | 说明 |
| --- | --- | --- | --- |
| agentId | string | 必填、非空 | 专家 ID，检索选中后作为筛选值 |
| taskId | string 或 null | 可空 | 专家任务 ID，缺失时同组内排在最后 |
| expertName | string 或 null | 必填、可空 | 专家名称；为空时页面回退显示 agentId |
| visibilityStatus | string 或 null | 可空 | 状态未知或缺失时排在已知状态之后，仍可检索 |
| versionNo | integer 或 null | 必填、可空 | 版本号 |
| versionId | integer 或 null | 必填、可空 | 版本 ID |
| creatorName | string 或 null | 必填、可空 | 创建人姓名 |
| creatorId | string 或 null | 可空 | 创建人 ID |

请求示例：`{}`。

成功响应示例：

```json
{"code":200,"message":"成功","success":true,"data":[{"agentId":"agent-01","taskId":"task-01","expertName":"财富顾问","visibilityStatus":"PUBLISHED","versionNo":3,"versionId":301,"creatorName":"示例人员","creatorId":"user-01"}]}
```

所有监控查询只保留 `agentId` 为非空白字符串的专家，其他字段不参与过滤。空数组或全部被过滤时目录接口返回 `{"code":200,"message":"成功","success":true,"data":[]}`。专家服务地址未配置、网络调用失败、响应体为空或 `experts` 缺失、非数组时仍返回监控数据源错误 `10006`。

## 接口执行和上游调用统计

`POST /api/v1/interface-monitor/overview`、`/interfaces`、`/summary` 和 `/trend` 共用以下查询参数。总览和详情汇总按整个区间计算，接口列表按接口分组，趋势单日按 10 分钟分桶、跨日按自然日分桶。参数校验失败返回 `10000`，ClickHouse 查询失败返回 `10006`。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| startDate | string | 必填，开始日期，`YYYY-MM-DD` |
| endDate | string | 必填，结束日期，包含该日 |
| interfaceId | string | 指定平台配置接口 |
| agentId | string | 指定领域专家 |
| unattributedOnly | boolean | 默认 false，查询未归属调用。与 `agentId` 互斥 |

日期按服务本地日期校验，最早为当天向前推六个自然月。服务通过 MyBatis 和 ClickHouse JDBC 查询 `LQ13_DataGovernance.interface_monitor_offline_daily_all`，按 `stat_date` 过滤分区。接口执行和上游调用的指标及覆盖行均按 `(stat_date, bucket_start, row_kind, interface_id, agent_id, metric_scope)` 全局去重后再汇总。同键指标取已有 `statistics_completed_at` 最新的完整记录，覆盖行只计一次。历史同键指标无时间且内容冲突时返回 `10006`，应使用完整明细重算所选日期。此规则同样适用于总览、列表、排行、趋势、详情和专家执行对比。自定义日期的截止边界为结束日期次日零点。接口名称和负责人按聚合键从 MySQL `api_interface` 批量查询；接口负责人姓名和 ID 取 `created_by_name`、`created_by_id`。专家名称和负责人使用本次请求加载的专家目录，姓名和 ID 取 `expertName`、`creatorId`、`creatorName`，无法匹配时名称回退为 agentId。

计数、比率、耗时及吞吐都只汇总已发布覆盖的原始 10 分钟指标桶。按自然日或整个区间聚合时，分子和覆盖秒数使用同一组桶。已发布的空闲桶计入覆盖秒数。

重算时从 `interface_monitor_event_all` 读取各分片。统计日内，接口执行按 `execution_id`、下游请求按 `attempt_id` 分别去重，每种标识的 `START` 和 `FINISH` 各保留最早的一条。同一时刻的事件按 `event_id`、接口、专家顺序确定归属。下游重试产生新 `attempt_id`，每次实际尝试单独计数。缺少相应执行或尝试标识的历史记录按 `event_id` 去重。开始、终态计数及活跃秒按保留事件的发生时间归桶。缓存与耗时使用同一条保留的终态。重发须保留原事件日期。

`data` 包含以下字段。

- `items` 的行包含 `key`、`name`、`bucketStart`、`bucketEnd`、`effectiveSeconds`、`execution` 和 `downstream`。桶时间为本地日期时间字符串，格式为 `yyyy-MM-dd HH:mm:ss.SSS`，例如 `2026-11-19 10:00:00.000`。
- `items[].ownerName` 和 `items[].ownerId` 均为可空字符串，分别表示负责人姓名和 ID。查无匹配记录、汇总或未归属时返回 null。列表表格的「负责人」列以 `名称/id` 展示，缺少一项时该项显示「—」，两项皆空时显示「—」。接口行字段示例为 `{"key":"local-api-1","name":"客户资产查询","ownerName":"示例人员","ownerId":"local-user-1"}`，其余字段省略。
- 两种口径均返回 `started_count`、`success_count`、`failure_count`、`timeout_count`、`cancelled_count`、`cache_read_count`、`cache_hit_count`、`expert_count`、`interface_count`、`average_qps`、`success_tps`、`error_rate`、`timeout_rate`、`cache_hit_rate`、`p95_millis`、`p99_millis`。错误率使用配置接口的业务成功判断，指标无统计口径时比率和耗时返回 null。
- `coverage` 的行包含 `available_from`、`available_through`、`effective_seconds`、`statistics_completed_at`。时间字段可为 null，非空值使用同一毫秒格式。
- `statisticsCompletedAt` 是所查询的离线数据中最晚的统计完成时间，使用同一毫秒格式，无覆盖时返回 null。

### 列表排序

接口列表、专家列表和专家执行对比在服务端对全部匹配行排序，响应结构沿用 `data.items`。页面按返回顺序分页。以下排序参数可省略，默认按相应次数降序。

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `sortBy` | string 或 null | 与 `sortDirection` 同时传入，字段取值见下表 |
| `sortDirection` | string 或 null | `asc` 为升序，`desc` 为降序 |
| `sortScope` | string 或 null | 仅 `/expert-executions` 支持，`execution` 为配置接口执行，`downstream` 为下游实际 HTTP 请求，默认 `execution`；历史请求值 `upstream` 仍兼容 |

| POST 端点 | 可排序字段 | 默认字段 |
| --- | --- | --- |
| `/interfaces` | `started_count`、`expert_count`、`active_second_p95_qps`、`active_second_p95_success_tps`、`peak_qps`、`error_rate`、`p95_millis`、`downstream_p95_millis`、`cache_hit_rate` | `started_count` |
| `/experts` | `batch_started_count`、`batch_success_rate`、`batch_average_millis`、`batch_p95_millis`、`batch_qps`、`batch_success_tps` | `batch_started_count` |
| `/expert-executions` | `started_count`、`share`、`active_second_p95_qps`、`active_second_p95_success_tps`、`peak_qps`、`error_rate` | `started_count` |

所有指标使用原始数值，百分比按比例值比较；`p95_millis` 按配置执行耗时排序，`downstream_p95_millis` 按下游请求耗时排序。0 正常参与排序，缺失值在升序和降序时均置底。同值按名称和标识排定次序。专家对比占比在同一口径下使用共同分母，按对应次数得到相同顺序。排序字段、方向或口径非法时返回 `10000`。

请求示例为 `POST /api/v1/interface-monitor/experts`，请求体为 `{"startDate":"2026-11-27","endDate":"2026-11-27","sortBy":"batch_success_rate","sortDirection":"desc"}`。当三位专家的成功率分别为 100%、9% 和缺失时，响应中的 `data.items` 依此排列，各行结构见[专家列表](#post-apiv1interface-monitorexperts)。

### 吞吐指标

`overview`、`interfaces`、`experts`、`summary`、`trend` 中返回的完整 `execution`、`downstream` 指标对象均包含以下字段。`downstream` 对应新埋点值 `DOWNSTREAM`；历史离线行中的 `UPSTREAM` 会在查询时归一为 `downstream`。各 POST 请求的参数、校验和错误码沿用现有约定。

| 字段 | 类型 | 必填 / 可空 | 说明 |
| --- | --- | --- | --- |
| active_second_p95_qps | integer (int64) | 必填、可空 | 活跃秒开始次数的第 95 百分位 |
| active_second_p95_success_tps | integer (int64) | 必填、可空 | 活跃秒成功完成次数的第 95 百分位 |
| peak_qps | integer (int64) | 必填、可空 | 活跃秒开始次数的最大值 |

自然秒按事件发生时间划分。开始或结束事件使该秒成为活跃秒。两个 P95 使用同一组活跃秒，缺少开始或成功完成事件的秒分别计 0。先在查询分组和指标口径内按同一秒合并计数，再排序取第 `ceil(0.95 × 活跃秒数)` 项。没有活跃秒或分组包含尚未生成秒级计数的指标行时，三项均为 null。

请求示例 `POST /api/v1/interface-monitor/interfaces`，请求体为 `{"startDate":"2026-11-19","endDate":"2026-11-19"}`。响应指标片段如下。

```json
{"active_second_p95_qps":20,"active_second_p95_success_tps":18,"peak_qps":31}
```

## POST /api/v1/interface-monitor/refresh

`periodType` 为必填字符串，取值 `day`、`week`、`month`、`hour`。日、周、月分别从当天、本周周一、本月第一天开始，`offset` 为整数，默认 0，取值 0 至 4294967295。0 表示当前周期，只更新截至触发时已闭合的桶。正数向历史回退相应周期并更新整个周期。

`hour` 只接受省略或为 0 的 `offset`。`hours` 为可空正整数，省略或传 `null` 时默认 2，仅在 `hour` 模式可传非空值。接口执行统计使用 10 分钟桶，批量请求统计使用 1 分钟桶。小时模式分别向下对齐到各自的桶边界，再向前回看指定时长，只写对应窗口内的指标和覆盖记录。跨午夜按天处理，保留日内去重和批量专家归属规则。例如 14:37 请求 `{"periodType":"hour"}`，接口执行窗口为 [12:30, 14:30)，批量请求窗口为 [12:37, 14:37)。指定 4 小时可传 `{"periodType":"hour","hours":4}`。

接口校验周期、偏移和小时数，参数不合法时返回 `10000`。校验通过并提交后台任务后立即响应。HTTP 状态沿用 `200`，响应中的 `code` 为整数，`message` 为字符串，`data` 为 `null`，`success` 为布尔值。成功响应只表示任务已接收，页面无需重查报表。后台开始执行时计算统计范围，早于 ClickHouse Date 起点的日期在后台记录失败。

应用通过 MyBatis 和 ClickHouse JDBC 从 `interface_monitor_event_all` 生成指标，逐日通过 `INSERT INTO` 直接写入 `interface_monitor_offline_daily`。正式表使用 `ReplicatedReplacingMergeTree()`，以 `(stat_date, bucket_start, row_kind, interface_id, agent_id, metric_scope)` 为覆盖键，重算时整行替换计数、耗时聚合状态和桶内活跃秒计数。各分片及查询分布式表须包含 [秒级计数列](../database/clickhouse-monitor-second-counts.sql)，且事件分布式表须覆盖要重算范围内的完整事件。每个日期先写指标并把计算开始时间填入已有 `statistics_completed_at`，再写覆盖和实际完成时间。上线去重版本后需使用完整原始事件重算受影响日期。后台任务执行失败时记录服务端错误日志，已写入的数据保留，可重新提交同一周期。请求示例为 `{"periodType":"week","offset":1}`，接收成功响应为 `{"code":200,"message":"成功","data":null,"success":true}`。

生产环境使用 `CLICKHOUSE_JDBC_URL`、`CLICKHOUSE_USER`、`CLICKHOUSE_PASSWORD` 配置读写账号。JDBC 需指向可写的 ClickHouse 节点，正式表须是查询表 `interface_monitor_offline_daily_all` 的数据来源。同一覆盖键的写入必须路由到相同分片。刷新在单个实例内串行执行，部署时须保证只有一个刷新执行方。当前表未配置版本列，按写入顺序替换。刷新同时读取各分片在重算范围内的旧指标键。新结果和旧键按原统计粒度合并，失去全部事件的旧键写入同批次的零指标，查询时先选最新整行，再排除零指标。时间或归属更正涉及多个统计日时，须覆盖所有受影响的日期并使用完整原始明细。刷新过程中可能读到新旧混合数据，失败后须重试。Mock 联调时设置 `APP_MONITOR_MOCK_ENABLED=true`。

### 全局汇总与排行榜

`POST /api/v1/interface-monitor/overview` 在成功响应的 `data` 中返回 `overview`。总览和榜单应用相同的日期、接口及专家筛选。日期校验和错误码沿用上文。

`executionCount`、`failureCount`、`affectedInterfaceCount`、`affectedExpertCount` 为非负整数。受影响数仅计有失败的分组，专家数排除未归属。 `errorRate` 为失败数除以成功加失败数，`p95Millis` 为整体执行耗时百分位。无分母或样本时对应值为 null。

`interfaceFailureTop`、`interfaceLatencyTop`、`expertFailureTop` 为数组，每榜最多 10 项，按指标降序，再按名称和标识排序。每项包含字符串 `key`、`name`、可空字符串 `ownerName`、`ownerId` 及执行指标 `execution`。负责人字段取值同列表。失败榜展示 `failure_count` 和可空的 `error_rate`，耗时榜展示 `p95_millis` 和非负整数 `latency_sample_count`。

请求示例为 `{"startDate":"2026-11-19","endDate":"2026-11-19"}`。

空数据的 `overview` 示例：
```json
{"executionCount":0,"completedCount":0,"failureCount":0,"affectedInterfaceCount":0,"affectedExpertCount":0,"errorRate":null,"p95Millis":null,"interfaceFailureTop":[],"interfaceLatencyTop":[],"expertFailureTop":[],"resultDistribution":[{"name":"成功","count":0,"percentage":null},{"name":"其他失败","count":0,"percentage":null},{"name":"超时","count":0,"percentage":null},{"name":"取消","count":0,"percentage":null}]}
```

### 总览请求结果分布

POST `/api/v1/interface-monitor/overview` 的请求参数及原有响应字段保持现有约定，新增以下字段，均由后端按当前日期、接口和专家条件计算。

| 字段 | 类型 | 必填 / 可空 | 说明 |
| --- | --- | --- | --- |
| data.overview.completedCount | integer (int64) | 必填、非空 | 已结束调用数，成功 + 失败 + 取消 |
| data.overview.resultDistribution | array | 必填、非空 | 固定按成功、其他失败、超时、取消排序的四项 |
| resultDistribution[].name | string | 必填、非空 | 分类名称 |
| resultDistribution[].count | integer (int64) | 必填、非空 | 分类次数 |
| resultDistribution[].percentage | number | 必填、可空 | count / completedCount × 100，单位为百分数，四舍五入保留两位小数，分母为零时为 null |

超时属于失败，其他失败 = 失败 - 超时，四项互斥。分母包含取消，不包含尚未结束的调用，与错误率的分母不同。独立四舍五入后，占比总和可能与 100 存在舍入差异。无数据时 completedCount 和四项 count 均为 0，四项 percentage 均为 null。参数校验与错误码沿用本接口约定。

请求示例 `{"startDate":"2026-11-25","endDate":"2026-11-25"}`。响应新增字段片段如下，位于成功信封的 data.overview 中。

```json
{
  "completedCount": 144,
  "resultDistribution": [
    {"name": "成功", "count": 123, "percentage": 85.42},
    {"name": "其他失败", "count": 7, "percentage": 4.86},
    {"name": "超时", "count": 6, "percentage": 4.17},
    {"name": "取消", "count": 8, "percentage": 5.56}
  ]
}
```

## POST /api/v1/interface-monitor/batch-metrics

批量监控和专家列表的批量指标仅统计接口引擎的 `/batch-query` 和 `/batch-query/details`，兼容带 `/api/engine/v1/rule-data` 前缀的完整路径。重算在事件去重和专家归属前排除空入口及其他路径。查询历史分钟指标时同样过滤入口，保留所有覆盖记录。

按专家和日期统计两个批量入口的 HTTP 处理周期，接受现有 JSON 请求字段。startDate、endDate 必填，格式和六个月日期校验沿用现有规则。agentId 为可选字符串，unattributedOnly 为可选布尔值、默认 false，两者互斥。interfaceId 对本接口无筛选作用，内部接口表格由原查询处理。请求示例为 `{"startDate":"2026-11-27","endDate":"2026-11-27","agentId":"local-expert-1"}`。

成功响应沿用 code=200 信封，data 字段如下。参数错误返回 10000，ClickHouse 查询失败返回 10006。

| 字段 | 类型 | 必填 / 可空 | 含义 |
| --- | --- | --- | --- |
| summary | object | 必填、可空 | 已覆盖分钟合并后的整体指标，无覆盖为 null |
| points | array | 必填、非空 | 每个已覆盖自然分钟的指标，按时间升序，空闲分钟为 0 |
| coverage | array | 必填、非空 | 使用已有 available_from、available_through、effective_seconds、statistics_completed_at 结构，逐分钟发布 |
| statisticsCompletedAt | string | 必填、可空 | 最近统计发布时间，毫秒本地时间 |
| bucketSeconds | integer | 必填、非空 | 固定 60 |

summary 和 points 的每项均返回下表字段，计数为非负 int64。bucketStart、bucketEnd 为 `yyyy-MM-dd HH:mm:ss.SSS` 本地时间，结束边界不包含。summary 的边界覆盖全部已发布分钟，可能存在缺口，速率分母仅累计已覆盖分钟秒数。

| 指标 | 类型 | 必填 / 可空 | 口径 |
| --- | --- | --- | --- |
| startedCount | integer | 必填、非空 | 窗口内接收请求数 |
| successCount | integer | 必填、非空 | 所有查询项成功的完成请求数 |
| partialFailureCount | integer | 必填、非空 | 同时包含成功及失败项的完成请求数 |
| failureCount | integer | 必填、非空 | 全部失败或 HTTP 请求异常数 |
| cancelledCount | integer | 必填、非空 | 取消数，排除于完成 TPS 和耗时样本 |
| completedCount | integer | 必填、非空 | successCount + partialFailureCount + failureCount |
| latencySampleCount | integer | 必填、非空 | 已完成且记录 HTTP 总耗时的样本数 |
| averageMillis | number | 必填、可空 | 总耗时除以样本数，无样本为 null |
| p95Millis | number | 必填、可空 | 合并分钟耗时分布后取 P95，无样本为 null |
| qps | number | 必填、非空 | startedCount / 覆盖秒数 |
| completedTps | number | 必填、非空 | completedCount / 覆盖秒数 |
| successTps | number | 必填、非空 | successCount / 覆盖秒数 |
| partialFailureRate | number | 必填、可空 | partialFailureCount / completedCount，无完成请求为 null |
| failureRate | number | 必填、可空 | failureCount / completedCount，无完成请求为 null |
| bucketStart、bucketEnd | string | 必填、非空 | 指标对应范围的起止时间 |

批量请求统计的埋点对象是 `interface_monitor_batch_event`，每个批量 HTTP 请求由同一 `attempt_id` 的 `START`/`FINISH` 组成；历史 `attempt_id` 为空时回退到 `batch_id`。批量请求在统计日内按 `batch_id + attempt_id` 跨分片去重，`START` 和 `FINISH` 各取最早的一条。同一时刻的记录按入口、专家、`event_id` 顺序确定归属。重发须保留原事件日期。开始次数按保留的入口时间归桶，完成数、终态分类和耗时按保留的 HTTP 终态时间归桶。专家按整个批次统一归属，优先取带专家的最早 `FINISH`，其次取带专家的最早 `START`，均缺失时为未归属。重算在统计日前后各两日查找归属；跨日完成或终态迟到后，应重算受影响的开始日和结束日。耗时包括服务端读取请求、业务执行、结果转换及响应写出，客户端接收时间需要客户端侧采集。成功、部分失败及失败参与耗时，取消单列。切换前的 Controller 耗时保留原始记录，其分钟分布不参与 HTTP 平均值或 P95。区间内没有 HTTP 耗时时两个字段均为 null。

无数据响应示例为 `{"code":200,"message":"成功","success":true,"data":{"summary":null,"points":[],"coverage":[],"statisticsCompletedAt":null,"bucketSeconds":60}}`。一个空闲分钟的指标示例为 `{"startedCount":0,"successCount":0,"partialFailureCount":0,"failureCount":0,"cancelledCount":0,"completedCount":0,"latencySampleCount":0,"averageMillis":null,"p95Millis":null,"qps":0,"completedTps":0,"successTps":0,"partialFailureRate":null,"failureRate":null,"bucketStart":"2026-11-27 00:00:00.000","bucketEnd":"2026-11-27 00:01:00.000"}`。

### 迁移和数据覆盖

本机表结构见 [批量监控建表脚本](../database/clickhouse-monitor-batch.sql)，其集群名为 local_monitor。批量刷新从分布式原始事件表计算全量结果，写入 `CLICKHOUSE_JDBC_URL` 所连节点的本地 `interface_monitor_batch_minute`。`batch-metrics` 和 `experts` 从 `interface_monitor_batch_minute_all` 读取，按 `(stat_date, bucket_start, row_kind, entrypoint, agent_id)` 全局去重，再汇总计数与耗时。覆盖行只计一次，指标行按已有 `statistics_completed_at` 选时间最新的完整记录。刷新时将指标开始计算的时间写入该字段，页面统计完成时间仍来自覆盖行。

批量分钟统计随 refresh 请求生成，并为指定周期内每个已闭合的自然分钟发布覆盖。已刷新的分钟没有批量事件时，计数和吞吐返回 0，耗时及无分母比率返回 null。重算同样读取各分片的旧指标键，对失效的分钟、入口或专家组合写入零指标。刷新中可能读到新旧指标，统计失败需重试同一周期。上线后使用完整原始事件重算受影响日期。历史同键指标无时间且内容有冲突时，查询返回 `10006`，也需使用新版重算。

迁移文件不会启动 Kafka 或发布 Flink 作业。引擎事件映射需同步采用 api-config 项目 sql/flink/interface_monitor_kafka_to_clickhouse.sql 的 BATCH_STARTED/BATCH_FINISHED 映射。若事件被迟到写入已发布分钟，应重算受影响的日期。

本机验收依次执行 [批量样例](../database/clickhouse-monitor-batch-local-seed.sql)和[内部接口样例](../database/clickhouse-monitor-batch-local-interface-seed.sql)，再调用 refresh 生成统计。样例使用 local-batch- 前缀、local-expert-1、local-expert-2 及未归属专家，和正式业务请求区分。重复执行样例通过事件标识去重。

## POST /api/v1/interface-monitor/experts

专家列表沿用现有成功信封和 `data.items` 结构，新增 `items[].batch`，使用与 `/batch-metrics` 的 `summary` 相同的字段、类型与业务处理周期口径。内部 `execution` / `downstream` 字段保留用于已有内部调用数据，不作为专家列表的展示指标。列表中的专家名称和负责人使用本次请求加载的专家目录；筛选下拉使用 `/expert-catalog`，不再从统计结果反推候选项。未归属仍由统计数据单独展示。

请求参数 `startDate`、`endDate` 为必填日期字符串，`agentId` 为可选字符串，`unattributedOnly` 为可选布尔值、默认 false，与非空 `agentId` 互斥。`interfaceId` 即使传入也不参与此接口筛选。日期校验、HTTP 200 信封及错误码 10000 / 10006 沿用上文。

`batch` 为可选对象：查询范围没有批量统计覆盖时省略，前端显示「—」；已有覆盖但该专家无批量事件时返回零计数、零吞吐，耗时和无分母比率为 null。其 `bucketStart` / `bucketEnd` 在零事件对象中可为 null，列表不使用这两个字段。专家聚合先筛选已发布覆盖的分钟，再按专家合并两个入口的计数与耗时分布。每个专家的 QPS 和成功 TPS 分母均为查询范围内全部已覆盖分钟的秒数，包含空闲秒，跨天 P95 合并分布后计算。`coverage` 和 `statisticsCompletedAt` 对应批量请求覆盖，无批量覆盖时分别为 `[]` 和 null。

页面展示批量请求数、成功率、平均耗时、P95 耗时、QPS 和成功 TPS；成功率为 `successCount / completedCount`，已完成包含全部成功、部分失败和失败，取消不参与分母，无已完成批次时为 null。列表默认按批量请求数降序，吞吐单位为次/秒。

请求示例：`{"startDate":"2026-11-27","endDate":"2026-11-27","agentId":"local-expert-1"}`。成功响应的批量指标片段（位于 `data.items[0]`，省略保留的内部指标字段）：

```json
{
  "key": "local-expert-1",
  "name": "财富顾问",
  "ownerName": "示例人员",
  "ownerId": "local-user-1",
  "batch": {
    "startedCount": 180,
    "successCount": 120,
    "partialFailureCount": 40,
    "failureCount": 20,
    "cancelledCount": 0,
    "completedCount": 180,
    "latencySampleCount": 180,
    "averageMillis": 5414.444444444444,
    "p95Millis": 70000,
    "qps": 0.05,
    "completedTps": 0.05,
    "successTps": 0.03333333333333333,
    "partialFailureRate": 0.2222222222222222,
    "failureRate": 0.1111111111111111,
    "bucketStart": "2026-11-27 00:00:00.000",
    "bucketEnd": "2026-11-27 01:00:00.000"
  }
}
```

示例假设覆盖 3600 秒，实际吞吐按返回的已覆盖时长计算。

## POST /api/v1/interface-monitor/summary：接口缓存状态

请求沿用现有日期、接口和专家筛选：`startDate`、`endDate` 为必填 `YYYY-MM-DD` 字符串，`interfaceId`、`agentId` 为可选字符串，`unattributedOnly` 为可选布尔值、默认 false，与非空 `agentId` 互斥。校验、成功信封及错误码 10000 / 10006 沿用上文。

响应新增 `data.cacheEnabled`：可选 boolean，关联 `api_interface.id = interfaceId` 与 `api_interface_version.interface_id`，按 `published_version = version_no` 读取当前已发布配置的 `cache_enabled`。false 表示明确关闭，true 表示明确开启。未指定接口、接口已删除、无已发布版本或开关为空时省略该字段，表示无法确定；不会使用草稿开关或命中率推断。该状态是当前发布配置，不代表查询历史日期的配置。

页面仅在 `cacheEnabled: false` 时在卡片内容区居中显示「未开启缓存」，隐藏百分比和缓存命中率区间图；true 时即使命中率为 0 也保留区间图；字段缺失时显示「缓存配置未知」并保留原图，不标记未开启。累计指标与其他图表保持原口径。

请求示例：`{"startDate":"2026-11-27","endDate":"2026-11-27","interfaceId":"local-iface-1"}`。响应新增字段片段：`{"cacheEnabled":false}`，位于原成功信封的 `data` 内；原有 items、coverage、statisticsCompletedAt 保留。配置未关联时原响应中不出现 cacheEnabled。

本机缓存四态验收：执行 [MySQL 缓存配置样例](../database/mysql-monitor-cache-local-seed.sql)，仅调整 local-iface-1/2/3/4。账户查询（local-iface-1）关闭缓存，资产与理财持仓汇总（local-iface-2）开启缓存且当前样例命中率为 0，长名称批量查询接口（local-iface-3）不关联发布版本、配置未知。前三种沿用现有 ClickHouse 监控样例。再执行 [ClickHouse 命中样例](../database/clickhouse-monitor-cache-hit-local-seed.sql) 并刷新当天统计，新增「缓存命中验证查询」（local-iface-4）：缓存开启，20 次成功执行，10 次命中与 10 次未命中，命中率 50%。事件固定标识，重复执行同一天样例按 FINAL 去重。

## POST /api/v1/interface-monitor/expert-executions

用于接口展开下的领域专家对比，统计对象为**当前接口内**按专家分组的接口逻辑调用和上游实际请求，不统计整批 HTTP 请求。复用内部通用聚合查询；原 `/experts` 的批量请求列表仍忽略接口筛选，不受本次调整影响。

| 请求字段 | 类型 | 必填/可空 | 规则 |
| --- | --- | --- | --- |
| startDate | string | 必填、不可空 | YYYY-MM-DD，沿用最近六个月日期校验 |
| endDate | string | 必填、不可空 | YYYY-MM-DD，包含结束日，不能早于开始日 |
| interfaceId | string | 必填、不可空 | 非空白接口标识，所有返回指标均限定该接口 |
| agentId | string | 可选、可空 | 进一步限定专家 |
| unattributedOnly | boolean | 可选，默认 false | 与非空 agentId 互斥 |

成功响应沿用 `code:200`、`success:true` 信封。`data.items` 为专家分组数组，每项 key/name、bucketStart/bucketEnd、effectiveSeconds、execution/downstream 的字段、类型与空值口径沿用本文通用监控指标定义；不返回 batch。key 可为空字符串表示未归属，execution/downstream 始终为对象。data.coverage 和 data.statisticsCompletedAt 使用内部执行统计覆盖。无匹配事件时 items 为 []，无覆盖时 statisticsCompletedAt 可为 null。无配置专家名称时沿用名称回退规则。

页面按日期和接口查询所有专家，再应用外层专家筛选决定显示哪些行。占比的分母分别为此接口全部专家和未归属的 execution.started_count、downstream.started_count 总数。分母为 0 显示「—」。专家上下两行共用六指标列，按所选口径的原始指标值排序，缺失值置底，分组两行不拆开。

接口、日期或专家条件无效返回业务错误码 10000（缺少接口提示「请选择需要对比的接口」）；统计数据源错误沿用 10006，HTTP 200 业务信封约定保持一致。

请求示例：`{"startDate":"2026-11-27","endDate":"2026-11-27","interfaceId":"local-iface-4"}`。实际样例响应 data.items[0] 的指标片段：`{"key":"local-expert-1","name":"财富顾问","execution":{"started_count":20,"cache_read_count":20,"cache_hit_count":10,"cache_hit_rate":0.5},"downstream":{"started_count":0}}`。完整响应同时保留上述通用指标对象的所有字段、覆盖和统计完成时间；本例省略未变化字段。

## 页面指标和图表

时间按北京时间归桶，查询包含所选结束日。开始次数按开始事件归桶，成功、失败、取消及耗时按终态事件归桶，因此同一时间窗的开始数与已结束数可以不同。两个事件口径独立计算。接口执行按执行标识计数，上游按实际尝试标识计数，重试会增加上游次数。每个口径内先完成全局去重，再计算计数、比率和分位数。

| 接口指标 | 技术口径 |
| --- | --- |
| 执行次数、成功次数、失败次数、超时次数、取消次数 | 分别统计开始、成功终态、失败终态、超时失败终态和取消终态。超时属于失败。 |
| QPS、成功 TPS | 开始次数、成功次数分别除以已发布的 10 分钟桶秒数之和，包含已覆盖的空闲秒。 |
| 活跃 P95 QPS、活跃 P95 成功 TPS、峰值 QPS | 同一自然秒先合并计数。只使用有开始或终态的秒，对开始次数和成功次数分别取第 `ceil(0.95 × 活跃秒数)` 项，峰值取开始次数最大值。无活跃秒或缺少历史秒级数据时为空。 |
| 错误率、超时率 | 失败次数、超时次数分别除以成功加失败次数。分母为零时为空。 |
| P95 / P99 耗时、耗时样本数 | 仅使用有耗时的成功、失败终态。合并 t-digest 状态取近似分位数，单位毫秒。无样本时分位数为空。 |
| 缓存读取数、命中数、命中率 | 仅接口执行终态的 HIT、MISS、READ_ERROR 计入读取，HIT 计入命中。命中率为命中数除以读取数。页面另用接口当前发布配置展示是否开启缓存。 |
| 接口数、专家数 | 按有接口执行开始事件的标识精确去重，专家数排除未归属。总览的受影响接口数和专家数按有接口执行失败的分组数计算，受影响专家数排除未归属。 |

| 页面组件 | 技术口径 |
| --- | --- |
| 接口视图「请求结果分布」 | 接口执行成功、其他失败、超时、取消四类互斥。其他失败为失败减超时，占比以成功加失败加取消为分母。 |
| 接口视图「调用趋势」 | 调用量展示开始、失败、超时三条线，失败与超时存在包含关系。其余选项展示错误率或 P95、P99 耗时。单日每 10 分钟一点，跨日每自然日一点。 |
| 接口三个 Top 10 | 分别按接口执行开始数、失败数和 P95 耗时降序。计数榜要求指标大于零，耗时榜要求至少一个样本。 |
| 接口列表和展开详情 | 列表按接口展示执行次数、活跃 P95 QPS、活跃 P95 成功 TPS、峰值 QPS、错误率、配置执行 P95、下游请求 P95 和缓存命中率；两个 P95 分别展示 `EXECUTION`（一次配置接口完整执行）和 `DOWNSTREAM`（一次实际下游 HTTP 尝试），均支持按原始值排序。详情按配置执行与下游请求展示执行次数、吞吐、P95/P99、错误率与超时率及接口缓存命中率。详情吞吐卡片的汇总值是整个查询窗的活跃 P95，折线点是桶内平均吞吐。 |
| 接口详情「专家对比」 | 按专家分别展示接口执行和下游请求的开始次数、占比、活跃 P95 QPS、活跃 P95 成功 TPS、峰值 QPS 和错误率。占比分母使用同接口、同口径下全部专家及未归属的开始次数，页面选中专家只筛展示行。 |
| 专家列表和批量请求概览 | 批量请求数为 HTTP 接收次数，完成数为全部成功、部分失败和失败之和，成功率为全部成功除以完成数。QPS、完成 TPS、成功 TPS 分别为接收数、完成数、全部成功数除以已覆盖分钟的总秒数。平均耗时为 HTTP 样本总耗时除以样本数，P95 合并样本分布后计算。 |
| 专家视图及详情「请求结果分布」 | 全部成功、部分失败、失败、取消四类互斥。分母为完成数加取消。 |
| 专家视图及详情「批量请求趋势」 | 每自然分钟一点。吞吐展示 QPS、完成 TPS、成功 TPS。耗时展示平均耗时和 P95。结果展示部分失败数除以完成数、失败数除以完成数及取消数。 |
| 专家三个 Top 10 | 排除未归属，分别按接收数、部分失败加失败数、HTTP P95 耗时降序。失败批次率提示以完成数为分母。计数榜要求指标大于零，耗时榜要求有效样本。 |
| 请求链路 | 按批次展示原始阶段和关联事件。链路列表及详情使用下列明细接口。 |

## POST /api/v1/interface-monitor/chain-statistics

链路监控按专家请求统计。批量监控保留原有接口和专家统计。链路追踪承接明细。浏览器请求使用本文开头的代理前缀。

| 请求字段 | JSON 类型 | 约束 |
| --- | --- | --- |
| startTime、endTime | string | 必填且非空，北京时间 `yyyy-MM-dd HH:mm:ss.SSS`，开始早于结束，最早为今日往前六个月的零点，结束最晚为明日零点。按入口开始时间左闭右开 |
| expertId | string | 可选，最长 256 字符，缺省、null 或空串查全部，否则按专家 ID 精确筛选 |

请求示例

```json
{"startTime":"2026-12-17 14:00:00.000","endTime":"2026-12-17 15:00:00.000","expertId":"agent-01"}
```

成功信封中的 data 为对象，下列字段除特别说明外均必返、非空。数组无数据时返回空数组。

| 字段 | JSON 类型 | 含义 |
| --- | --- | --- |
| summary | object | 整个筛选范围的链路指标 |
| trend | object[] | 只返回有请求的时段。跨度不超过 24 小时按分钟，否则按北京时间自然日聚合。每项含链路指标及 minute（string，与请求时间格式一致，取时段起点） |
| trend[].p90Millis、experts[].p90Millis | integer 或 null | 必返，分别按趋势时段、专家（含未归属）分组，与同组 P95 使用相同的已完成且耗时有效的链路样本，取端到端耗时第 90 百分位数，单位毫秒。无有效样本时为 null |
| experts | object[] | 每项含链路指标、expertId 和 expertName（string）、interfaces（覆盖率对象数组）。未归属的 ID 为空串，名称为“未归属”，不计入专家个数 |
| interfaces | object[] | 整个筛选范围的配置接口覆盖率数据 |
| 链路指标 total、success、failure、cancelled、pending、unknown | integer | 依次为发起、成功、失败（全部失败和部分失败）、取消、未结束数量及兼容字段 unknown（固定为 0）。完成数为成功加失败。成功率为成功数除以完成数，无分母显示“—” |
| 链路指标 elapsedSamples、avgMillis、p95Millis | integer、number 或 null、number 或 null | 已完成且有有效耗时的链路样本数、平均及 P95 毫秒耗时。无有效样本时两项耗时为空 |
| 覆盖率对象 interfaceId、interfaceName、chainCount | string、string、integer | 配置接口 ID、名称、使用该接口的去重链路数。除以同层 total 得覆盖率。每位专家的使用接口数取其 interfaces 的长度 |

按[既有事件关联规则](interface-monitor-external-trace-fields.md)区分同一 traceId 下的不同客户级执行。按 traceId 和 batchId 组合分组，要求二者非空。除模块外，有数据的事件均可形成链路，不再要求必须存在 WORKFLOW 或 SERVICE 入口；链路入口取该组合中最早的 `started_at`，缺失时回退到 `occurred_at`，同一时间按 `event_id` 稳定排序。任务监控链路模式、链路监控统计和链路追踪详情统一使用完整链路结果。链路列表按 `root_start` 进入查询区间，明细表中同批次事件不再以窗口结束截断。默认批量模式仍保留原有批量入口窗口，用于批量 HTTP 调用摘要和非链路模式下的下钻。缺少入口类型、专家或接口信息时仍保留链路并按可用字段统计。一次执行内多次批量 HTTP 请求只计一条链路，未进入引擎也计入。所有层级共同判定：FINISH 的 SUCCESS 为成功，FAILURE、FAILED 和规则查找或解析失败事件为失败，PARTIAL_FAILURE 同时表示成功和失败。两者并存为部分失败，仅失败为全部失败，仅成功为成功；二者均无时，有 CANCELLED 终态为已取消，否则为未结束。结束时间取最后一条有效结果的发生时间。只统计 EXECUTION 开始事件中非空的配置接口 ID，同链路去重，含缓存命中和执行失败。上游重试不重复计数。各接口覆盖率可重叠。参数错误返回 10000，监控数据源错误返回 10006。

响应示例

```json
{"code":200,"message":"成功","success":true,"data":{
  "summary":{"total":1,"success":1,"failure":0,"cancelled":0,"pending":0,"unknown":0,"elapsedSamples":1,"avgMillis":820,"p95Millis":820},
  "trend":[{"minute":"2026-12-17 14:03:00.000","p90Millis":820,"total":1,"success":1,"failure":0,"cancelled":0,"pending":0,"unknown":0,"elapsedSamples":1,"avgMillis":820,"p95Millis":820}],
  "interfaces":[{"interfaceId":"i-01","interfaceName":"资产查询","chainCount":1}],
  "experts":[{"expertId":"agent-01","expertName":"财富专家","total":1,"success":1,"failure":0,"cancelled":0,"pending":0,"unknown":0,"elapsedSamples":1,"avgMillis":820,"p90Millis":820,"p95Millis":820,"interfaces":[{"interfaceId":"i-01","interfaceName":"资产查询","chainCount":1}]}]
}}
```

## POST /api/v1/interface-monitor/traces/query

默认批量模式（`chainMode` 为 false 或省略）仅将接口引擎 `/batch-query`、`/batch-query/details` 的 START 和 FINISH 作为批量请求，兼容带 `/api/engine/v1/rule-data` 前缀的完整路径。列表计数、入口选择、状态、专家归属、HTTP 错误和 HTTP 报文关键词匹配均排除空入口和其他路径。链路模式仍按全部链路事件确定入口和结果。

新增可选布尔字段 `chainMode`，省略或 false 沿用批量入口查询。直接进入链路追踪、重置、链路监控下钻均传 true，按链路统计的入口开始时间、专家归属、配置接口执行集合及最终结果筛选，不要求存在批量 HTTP 入口。专家行传 expertId，未归属行传 `unattributedOnly: true`，失败数另传 statuses 为 ["FAILURE","PARTIAL_FAILURE"]，接口覆盖率下钻传 interfaceId。`unattributedOnly` 与 `expert`、`expertId` 互斥。沿用原分页和信封。链路模式下 start.rootStatus 为必返非空 string，与本模式 statuses 的可选值一致，分别为 SUCCESS、FAILURE、PARTIAL_FAILURE、CANCELLED、PENDING，不接受 UNKNOWN。timeRange 取最早入口和最后有效结果的时间及差值，无有效终态时为空。入口 start.kind 取最早事件类型，finish.outcome 表示整条链路的聚合结果，finish.elapsedMillis 不作为批量耗时，未结束时 finish 为空。参数校验及数据源错误码同本文开头。

下钻示例 `{"chainMode":true,"timeMode":"CUSTOM","startTime":"2026-12-17 14:00:00.000","endTime":"2026-12-17 15:00:00.000","expertId":"agent-01","statuses":["FAILURE","PARTIAL_FAILURE"],"pageNumber":1,"pageSize":10}`。响应项关键字段示例 `{"start":{"kind":"SERVICE","rootStatus":"PARTIAL_FAILURE","batchId":"B1","traceId":"T1","attemptId":"R1","occurredAt":"2026-12-17 14:03:00.000"},"finish":{"outcome":"PARTIAL_FAILURE","elapsedMillis":null},"interfaces":[]}`。

链路模式的 `data.items[]` 只返回批量汇总，不返回 `batchCalls`。`interfaces` 固定为 `[]`，接口名称随链路详情加载。默认批量模式仍按入口查询。

链路模式下 `data.items[].start.chainType` 为必返非空字符串。对同一 `traceId + batchId` 读取窗口内的 WORKFLOW 事件，将 `task_type` 去除首尾空格并转大写。只出现 LIST 返回 `LIST`（名单），只出现 PLAN 返回 `PLAN`（方案），两者都出现返回 `MIXED`（混合），两者都未出现返回 `UNKNOWN`（未识别）。MODULE 和非工作流不提供分类依据。未收到工作流完成日志时可暂为 UNKNOWN，重新查询时按已入库事件判定。默认批量模式不返回该字段。

名单或方案筛选请求示例 `{"chainMode":true,"chainType":["LIST","PLAN"],"startTime":"2026-12-17 14:00:00.000","endTime":"2026-12-17 15:00:00.000","pageNumber":1,"pageSize":10}`。响应项片段 `{"start":{"traceId":"T1","batchId":"B1","occurredAt":"2026-12-17 14:03:00.000","kind":"SERVICE","chainType":"PLAN","rootStatus":"SUCCESS"}}`。

| 汇总字段 | JSON 类型 | 口径 |
| --- | --- | --- |
| batchCallCount | integer | 必返非空，仅计接口引擎批量查询请求，按下方批量调用明细规则去重，无调用为 0 |
| batchElapsedMillis | integer 或 null | 必返，各次有效 HTTP 耗时之和（毫秒），全部缺失为 null，0 有效 |
| interfaceCount | integer | 必返非空，链路内 EXECUTION START 的非空接口 ID 去重数，无记录为 0，不按调用累加 |

汇总字段示例 `{"batchCallCount":2,"batchElapsedMillis":760,"interfaceCount":3,"interfaces":[]}`。

列表批量调用次数、批量耗时和批量调用明细只采用 `interface_monitor_batch_event_all` 中接口引擎 `/batch-query` 和 `/batch-query/details` 的 START、FINISH，兼容带 `/api/engine/v1/rule-data` 前缀的完整路径。入口为空或其他路径不计入。一次批量请求即使包含多个配置接口、下游重试或规则失败也只计一次。工作流、模块和服务节点不增加批量调用次数。

默认模式按批量入口时间倒序查询。查询范围内先按 `batch_id` 选取最早的 `START`，再执行筛选和分页，每个批次一行。同一时刻按入口、专家、`event_id` 顺序选择。同一跟踪 ID 下的多个批次分别返回。

| 请求字段 | 类型 | 要求与匹配口径 |
| --- | --- | --- |
| timeMode | string | 可选，省略或 null 按 CUSTOM 处理。MINUTES、HOURS 分别为过去指定分钟、小时，DAY 为过去 24 小时，TODAY 为今日零点至当前，YESTERDAY 为昨日零点至今日零点，DAY_BEFORE_YESTERDAY 为前日零点至昨日零点，均不含结束时间。快捷模式每次请求按北京时间重新计算，忽略传入的起止时间。未知模式返回 10000 |
| duration | integer | MINUTES 必填 1–1440，HOURS 必填 1–24，缺失、null 或非法返回 10000。其他模式忽略 |
| startTime、endTime | string | CUSTOM 必填且非空，快捷模式可省略或为 null，`yyyy-MM-dd HH:mm:ss.SSS`，北京时间，左闭右开，开始时间必须早于结束时间，普通模式跨度最多 24 小时。chainMode 为 true 时与链路统计共用最近六个月的日期窗口，结束最晚为明日零点。超出返回 `10000` |
| traceId、batchId | string | 可选，精确匹配 |
| bbkIds | string[] | 可选，分行名称或分行编号数组，最多 45 项；名称按机构映射转换为编号，一级分行包含自身及直属下级，二级机构仅匹配自身，多值取并集 |
| sapId | string | 可选，客户经理 SAP ID，精确匹配 |
| errorMessage | string | 可选，按已采集的错误信息字面子串匹配，忽略英文大小写 |
| expert、interface | string | 可选，精确匹配 ID 或包含当前配置名称。配置缺失时可直接查询历史 ID |
| expertId、interfaceId | string | 可选，精确匹配专家 ID、接口 ID。有非空 ID 时优先使用 ID，同项的手输条件不参与匹配 |
| workflowId | string | 可选，仅 chainMode 为 true 时参与筛选，精确匹配链路内 WORKFLOW 事件的 nodeId，排除模块；其他模式忽略 |
| dataType | string 或 null | 仅链路模式支持，省略或 null 查全部，PROD 为正式，DEBUG 为调试。非法值或非链路模式传非空值返回 10000 |
| chainType | string[]、string 或 null | 可选，兼容单个字符串。各项去除首尾空白，忽略 null、空白项并去重。省略、null 或无有效选项时查全部。仅 `chainMode=true` 可指定 LIST、PLAN、UNKNOWN、MIXED，聚合后匹配任一选中类型，同时用于总数和分页。选择 LIST 和 PLAN 不包含 MIXED。非法值或非链路模式传非空条件返回 10000 |
| minElapsedSeconds | integer 或 null | 可选，仅 `chainMode=true` 时可设。总耗时下限为非负整数秒。省略或 null 不限制耗时。非链路模式传非空值、负数、小数或换算为毫秒后超出 int64 范围时返回 10000 |
| minBatchElapsedSeconds | integer 或 null | 可选，仅 `chainMode=true` 时可设。批量耗时下限为非负整数秒。省略或 null 不限制批量耗时。非链路模式传非空值、负数、小数或换算为毫秒后超出 int64 范围时返回 10000 |
| unattributedOnly | boolean | 可选，默认 false。为 true 时仅查询未归属链路（专家 ID 为空），与 `expert`、`expertId` 互斥；冲突返回 10000 |
| keyword | string | 可选，按字面子串匹配请求体、响应体、请求头名称或值、响应头名称或值，忽略英文大小写 |
| statuses | string[] | 可选，空数组或 null 查询全部状态。多值之间为或关系，可选 `SUCCESS`、`PARTIAL_FAILURE`、`FAILURE`、`CANCELLED`、`PENDING`，最多 5 项 |
| cacheStatuses | string[] | 可选，取值为 `ALL_HIT`（全部命中）、`PARTIAL_HIT`（部分命中）、`ALL_MISS`（全部未命中）、`READ_ERROR`（缓存读取异常）、`NOT_QUERIED`（未查询缓存），最多 5 项。空数组或 null 查询全部。 |
| pageNumber | integer | 可选，默认 1，最小 1。超出末页时返回最后一页 |
| pageSize | integer | 可选，默认 10，范围 1–100 |

两个耗时条件均在计数和分页前执行，与其他条件取交集。总耗时按 `timeRange.elapsedMillis >= minElapsedSeconds × 1000` 比较，批量耗时按 `batchElapsedMillis >= minBatchElapsedSeconds × 1000` 比较。指定下限时排除对应耗时为空的链路，下限为 0 时保留实际耗时为 0 毫秒的链路。

批量耗时按同一 `traceId + batchId` 从链路入口开始统计，截止到入口时间加配置的终态窗口（不含截止时刻）。仅累计上述接口引擎批量入口中 `latency_scope=HTTP` 且耗时非空的 FINISH。同一 `attempt_id` 按发生时间、事件 ID 取首个有效值，无调用标识的历史终态逐条累加。并行调用仍累加。

例如传入 `{"chainMode":true,"startTime":"2026-12-29 10:09:00.000","endTime":"2026-12-29 10:15:00.000","bbkIds":["755"]}`，匹配的惠州分行记录返回 `"start":{"bbkId":"752","bbkName":"惠州分行"}`（节选）。

组合查询示例 `{"chainMode":true,"startTime":"2026-12-15 16:54:00.000","endTime":"2026-12-15 16:56:00.000","minBatchElapsedSeconds":4,"minElapsedSeconds":12}`。响应项片段为 `{"batchElapsedMillis":4850,"timeRange":{"startedAt":"2026-12-15 16:54:57.000","endedAt":"2026-12-15 16:55:09.000","elapsedMillis":12000}}`。批量耗时下限改为 5 时该项不再匹配。

查询至少 12 秒的链路示例 `{"chainMode":true,"startTime":"2026-12-15 16:54:00.000","endTime":"2026-12-15 16:56:00.000","minElapsedSeconds":12}`。响应结构不变，命中项片段为 `{"timeRange":{"startedAt":"2026-12-15 16:54:57.000","endedAt":"2026-12-15 16:55:09.000","elapsedMillis":12000}}`。下限改为 13 时该项不再匹配。

快捷查询示例 `{"timeMode":"HOURS","duration":2}`，`{"timeMode":"YESTERDAY"}`，`{"timeMode":"DAY_BEFORE_YESTERDAY"}`。响应与下方自定义查询示例相同。

链路列表和统计按原始时间范围筛选入口。无论查询 24 小时还是 30 天，事件读取截止时间均为 `endTime` 加一次配置分钟数。链路详情从 `startedAt` 计算同一时长的截止时间。截止时刻不包含在内，前端无需传入截止时间。

筛选字符串首尾去空白，空值表示未指定该条件，单项最多 256 字符。`bbkIds` 会去重，空数组或 null 查询全部分行。工作流按链路内已采集的 `WORKFLOW` 节点标识筛选，与时间、专家、接口等条件按且组合。组合查询时，同时指定接口和错误时，两个条件必须命中同一个接口执行或上游事件。默认批量模式下，专家匹配和展示优先使用带专家的最早 `FINISH`，其次使用带专家的最早 `START`。链路模式不再使用查询结束后 10 分钟截断。默认批量模式仍使用 `app.monitor.trace-finish-window-minutes` 配置的读取窗口。仅默认批量模式的批次摘要及状态筛选使用最早 `FINISH` 的 `outcome`，没有终态时按 `PENDING` 匹配。同一开始时间按批次 ID 倒序分页。缓存状态按批次匹配。三档汇总仅统计上报 `HIT` 或 `MISS` 的接口执行终态。两者均有为部分命中，仅有 `HIT` 为全部命中，仅有 `MISS` 为全部未命中。读取异常单独标记，不计入三档汇总。没有命中、未命中或读取异常记录的批次可按未查询缓存筛选。多个缓存选项之间为或关系，缓存筛选与其他条件按且组合。非法缓存状态返回业务错误 10000。

关键字命中同一批次内任一批量 HTTP 或上游调用快照即可，与其他筛选条件按且组合。正文使用与快照详情一致的文本及历史 Base64 解码规则。匹配按批次开始日期查询快照，涵盖归在该日期下的跨日响应。只搜索仍可查询的已采集内容。关键字条件同时应用于总条数与分页，响应结构不变。字符串超长返回 `10000`，快照表查询失败返回 `10006`。

成功响应的 data 含数组 `items`、筛选后的整数总条数 `total` 及实际返回的整数页码 `pageNumber`，三者均非空。每项为批次对象，含 `start`、可空的 `finish`、可空的 `timeRange`、可空的 `expert`、去重的 `interfaces` 和 `cacheStatuses` 数组，以及可空的字符串 `matchedEventId` 和 `errorMessage`。`expert` 和 `interfaces[]` 名称对象的 `id`、`name` 均为字符串，缺少配置名称时 `name` 使用 ID。可空字符串 `ownerName`、`ownerId` 的取值同统计列表，例如 `{"id":"local-expert-1","name":"财富顾问","ownerName":"示例人员","ownerId":"local-user-1"}`。无终态时 finish 为 null，历史采集口径的 finish.elapsedMillis 为 null。`cacheStatuses` 最多返回一个汇总状态和一个读取异常标记，未查询缓存时返回空数组。例如，一个接口命中且另一个读取异常时返回 `["ALL_HIT","READ_ERROR"]`。

`start.bbkId` 为原始分行编号，`start.bbkName` 为实际机构的中文名称（二级机构保留自身名称），`start.sapId` 为客户经理 SAP ID；三者均可为空，详情 `events[]` 同样返回这三个字段。

链路模式的 `start.dataType` 为必返非空字符串。读取窗口内同一 `traceId + batchId` 任一事件的 `source` 为 `DEBUG` 时整条链路返回 `DEBUG`，其余返回 `PROD`。PROD 和空值均代表正式。批量 HTTP 事件无该字段，只有 HTTP 事件的链路按正式处理。筛选在计数和分页前执行。请求示例 `{"chainMode":true,"timeMode":"HOURS","duration":1,"dataType":"PROD"}`，响应项片段 `{"start":{"dataType":"PROD","bbkId":"110","bbkName":"北京分行","sapId":"S01"},"expert":{"id":"A01","name":"资产分析"}}`。

链路模式按同一 `traceId + batchId` 分别取分行、客户经理 ID 和归属专家的首个非空值，允许来自不同事件。按开始时间排序，分行和客户经理同时间按事件 ID 排序，专家同时间先按发生时间再按事件 ID 排序。各字段缺失时再从 MODULE 事件补齐，模块不单独形成链路或决定终态。列表筛选使用补齐后的值。分行无法映射时 `start.bbkName` 回退为分行编号，专家名称缺失时列表展示 `expert.id`。

| 时间字段 | 类型 | 口径 |
| --- | --- | --- |
| timeRange.startedAt、timeRange.endedAt | string | `timeRange` 非空时必填。北京时间 `yyyy-MM-dd HH:mm:ss.SSS`。链路模式按同一 `traceId + batchId` 取最早非模块入口时间和最后有效终态时间。默认批量模式取详情范围内全部可查询阶段的最早和最晚时间。 |
| timeRange.elapsedMillis | integer | `timeRange` 非空时必填，结束时间减开始时间，单位毫秒。起止相同为 0。链路模式无有效终态或结束早于开始时 `timeRange` 为 null。 |
| finish.elapsedMillis | integer 或 null | 仅默认批量模式表示所选入口的 HTTP 耗时（毫秒）。链路模式使用 列表字段 `batchElapsedMillis` 表示批量耗时，`timeRange.elapsedMillis` 仍为链路总耗时。 |

有数据的批次响应字段示例 `{"timeRange":{"startedAt":"2026-12-15 16:54:57.000","endedAt":"2026-12-15 16:55:09.000","elapsedMillis":12000},"finish":{"elapsedMillis":4850}}`，这里只展示时间相关字段。链路时间范围以批量入口为锚点，链路模式从明细表读取完整批次，查询筛选和批量入口排序保持原有口径。

请求示例 `{"startTime":"2026-12-02 00:00:00.000","endTime":"2026-12-03 00:00:00.000","expert":"财富","interface":"客户资产查询","errorMessage":"超时","statuses":["FAILURE","PARTIAL_FAILURE"],"cacheStatuses":["PARTIAL_HIT"],"pageNumber":1,"pageSize":10}`。

从下拉选择工作流并查询关键字的请求示例 `{"chainMode":true,"startTime":"2026-12-02 00:00:00.000","endTime":"2026-12-03 00:00:00.000","expertId":"local-expert-1","interfaceId":"local-iface-1","workflowId":"wf-customer-review","keyword":"X-Request-ID","pageNumber":1,"pageSize":10}`。

无命中响应 `{"code":200,"message":"成功","success":true,"data":{"items":[],"total":0,"pageNumber":1}}`。

## POST /api/v1/interface-monitor/traces/suggestions

查询专家或接口候选项，复用请求链路访问权限。候选项与查询日期和离线统计覆盖无关。页面中的专家检索框统一使用 `/expert-catalog` 全量目录并在前端本地检索；本接口的 `kind=expert` 仅保留兼容，每次请求同样只调用一次外部专家列表接口。`kind=interface` 仍从配置接口表查询。

| 请求字段 | 类型 | 要求与匹配口径 |
| --- | --- | --- |
| kind | string | 必填，`expert` 查询外部专家目录，`interface` 查询配置接口 |
| term | string 或 null | 可选，去除首尾空白后最多 256 字符，按名称或 ID 字面子串匹配。空值返回默认候选项 |

成功响应的 `data` 为数组，最多 20 项。每项的 `id` 和 `name` 均为非空字符串，名称为空时使用 ID。名称对象沿用可空的 `ownerId` 和 `ownerName`。专家候选保持专家目录的状态顺序，接口候选按精确 ID、名称和 ID 排序。同名的不同 ID 分别返回。无命中时返回空数组。类型或长度无效返回 `10000`，外部专家服务或配置库查询失败返回 `10006`。

请求示例 `{"kind":"expert","term":"财富"}`。

响应示例 `{"code":200,"message":"成功","success":true,"data":[{"id":"local-expert-1","name":"财富顾问","ownerId":null,"ownerName":null}]}`。

## POST /api/v1/interface-monitor/traces/batch-calls

点击批量耗时后查询单条链路，从入口时间起向后读取两天（左闭右开），不受列表结束时间截断。参数错误返回 `10000`，数据源错误返回 `10006`。

| 请求字段 | JSON 类型 | 要求 |
| --- | --- | --- |
| batchId、traceId | string | 均必填，去除首尾空白后 1–256 字符，取列表 start 同名字段 |
| startedAt | string | 必填，取列表 start.occurredAt，北京时间 `yyyy-MM-dd HH:mm:ss.SSS` |

请求示例 `{"batchId":"B1","traceId":"T1","startedAt":"2026-12-17 14:03:00.000"}`。成功时 `data` 为必返数组，无调用为 `[]`。每项字段如下：

| 字段 | JSON 类型 | 口径 |
| --- | --- | --- |
| eventId | string | 必返非空，该次调用首条可用 HTTP 事件 ID |
| attemptId | string 或 null | 批量 HTTP 调用 ID，历史记录可能为空或缺失 |
| interfaceCount | integer 或 null | 本次调用内，`parent_attempt_id` 指向该调用的 EXECUTION 事件中非空 `interface_id` 去重数，含缓存命中和失败；缺少关联标识时按下述规则补算 |
| startedAt、endedAt | string 或 null | 必返，分别为本次 HTTP START 和 FINISH 的发生时间，北京时间 `yyyy-MM-dd HH:mm:ss.SSS`，未采集的一端为 null |
| status | string 或 null | 必返，取本次 HTTP FINISH 的 outcome（SUCCESS、PARTIAL_FAILURE、FAILURE、CANCELLED），不是链路聚合结果。无 FINISH 为 PENDING，已结束但结果缺失时为空 |
| elapsedMillis | integer 或 null | 本次 HTTP FINISH 首个有效 `latency_scope=HTTP` 耗时（毫秒），未采集为 null，0 为有效值 |

同一 `trace_id + batch_id` 内按 `attempt_id` 合并起止事件，按首次出现时间、事件 ID 排序。只有 START 或只有 FINISH 也各保留一次。无调用 ID 的历史事件仅在恰好一条 START 后跟一条 FINISH 时配对，否则按每条无 ID 的 FINISH 展示；完全没有无 ID 的 FINISH 时按无 ID 的 START 展示。列表批量调用次数为数组长度；批量耗时累加所有非空耗时，全部缺失时显示“—”，并行时可超过链路总耗时。弹框序号从 1 开始，涉及接口数逐次相加，不跨调用去重，存在未知接口数时合计显示“—”。

优先按父调用 ID 精确关联。缺少关联标识时，单次调用按整条链路的执行接口去重；多次调用按能完整包含执行时间的窗口归属，只有一个候选时计入，多个候选时相关调用的接口数返回 null，显示“—”。无匹配接口时为 0。

响应示例：

```json
{"code":200,"message":"成功","success":true,"data":[{"eventId":"http-start-1","attemptId":"H1","interfaceCount":3,"startedAt":"2026-12-17 14:03:00.000","endedAt":"2026-12-17 14:03:00.400","status":"SUCCESS","elapsedMillis":400},{"eventId":"http-start-2","attemptId":"H2","interfaceCount":1,"startedAt":"2026-12-17 14:03:00.420","endedAt":"2026-12-17 14:03:00.780","status":"FAILURE","elapsedMillis":360}]}
```

## POST /api/v1/interface-monitor/traces/detail

链路模式命中记录时，`data.batch.start.chainType` 为必返非空字符串，枚举和判定规则同[链路列表](#post-apiv1interface-monitortracesquery)。请求无需传链路类型。响应片段 `{"batch":{"start":{"traceId":"T1","batchId":"B1","kind":"SERVICE","chainType":"PLAN"}}}`。节点仍使用 `events[].taskType`。默认批量模式不返回 `chainType`。链路模式详情按 `traceId + batchId` 读取完整明细，晚结束的工作流会在增量重算完成后反映到分类和时间范围。默认批量模式仍按入口开始时间计算读取截止时间。

两种模式的 `events` 均仅将上述两个引擎入口的 START 和 FINISH 返回为 HTTP 节点。默认批量模式的时间范围也排除其他 HTTP 入口。规则查找和解析失败仍作为独立事件保留，工作流、模块、服务、接口执行和下游调用沿用原有口径。

上线前按目标集群流程在事件表及查询分布式表应用[链路字段迁移](../database/clickhouse-monitor-trace-columns.sql)。

链路追踪详情传 `chainMode`（可选 boolean，默认 false）为 true，必填非空字符串 batchId、traceId、startedAt 分别来自列表 start.batchId、start.traceId、start.occurredAt。attemptId 为可空字符串，传入非空值时校验入口调用 ID。即使无批量调用也可定位入口。请求示例 `{"chainMode":true,"batchId":"B1","traceId":"T1","startedAt":"2026-12-17 14:03:00.000"}`。响应沿用下方 batch 和 events 结构，batch 的入口和终态与链路列表一致，返回实际接口名称数组，不返回 batchCalls、batchCallCount 和 interfaceCount；batchElapsedMillis 为 null。校验失败返回 10000，数据源错误返回 10006。

默认模式必填 `batchId` 和 `startedAt`，均为字符串。使用列表返回的 `start.batchId`、`start.occurredAt`。列表返回 `start.attemptId` 时一并传入，用于定位同一时间开始的不同 HTTP 调用。开始时间格式同列表，引擎事件从该时间向后读取最多两天。工作流和外部服务按同一 `batchId`、`traceId` 读取引擎入口前后各两天内的事件。请求示例 `{"batchId":"B-7F31A9","startedAt":"2026-12-02 10:42:16.208","attemptId":"HTTP-001"}`。

data 中的 `batch` 结构同列表项，专家及终态遵循相同选择规则，专家与接口名称对象携带同样的负责人字段。`events` 为必填的阶段数组，按事件时间和事件 ID 升序。批次未找到时返回 `{"code":200,"message":"成功","success":true,"data":{"batch":null,"events":[]}}`。

| 阶段字段 | 类型 | 口径 |
| --- | --- | --- |
| eventId、batchId、occurredAt | string | 非空，分别为事件 ID、批次 ID 和阶段时间 |
| traceId、entrypoint、agentId、agentVersion | string 或 null | 跟踪标识、入口路径、专家归属及版本。专家空字符串表示未归属。工作流、模块及服务的 agentVersion 取阶段事件 agent_version，未采集时可空 |
| bbkId、bbkName、sapId | string 或 null | 调用分行编号、映射后的中文分行名及客户经理 SAP ID。历史记录未采集时为空 |
| kind、phase | string 或 null | kind 为 HTTP、EXECUTION、DOWNSTREAM、RULE_LOOKUP、RULE_PARSE、WORKFLOW、SERVICE 或 MODULE；历史 `UPSTREAM` 事件返回时归一为 `DOWNSTREAM`。phase 为 START 或 FINISH。规则失败事件仅在详情返回，phase 为 FINISH，outcome 为 FAILURE。列表 start 只填入口元数据 |
| outcome、businessOutcome、writeOutcome | string 或 null | 阶段结果、批次业务结果、HTTP 写出结果。writeOutcome 为 WRITTEN、WRITE_ERROR、TIMEOUT、FAILED、CANCELLED 或 UNKNOWN |
| elapsedMillis、httpStatus | integer 或 null | 耗时和容器观察到的状态码。HTTP 阶段仅返回新口径耗时 |
| interfaceId、executionId、attemptId | string 或 null | 配置接口、批内共享执行和当前节点执行标识。规则失败阶段的 `attemptId` 标识所属 HTTP 请求。内部接口使用 `executionId` 作为节点执行标识。 |
| parentAttemptId | string，可省略 | 当前节点的直接父节点执行 ID。入口及没有关联数据的历史节点可省略。 |
| nodeId、nodeName、startedAt、snapshotDate | string，可省略 | 工作流或服务节点标识、执行时名称、实际开始时间和正文分区日期。外部节点的 `attemptId` 为本次调用 ID，`FINISH` 的 `occurredAt` 为结束时间。 |
| ruleId、ruleInterfaceName | string，可省略 | 调用前失败的规则 ID 与接口显示名称。无法识别所属接口时 interfaceId 为 null。没有名称时可用接口 ID |
| queryIndex | integer，可省略 | 失败查询项在原请求中的序号，从 1 开始。相同规则 ID 可以对应多个不同的查询项 |
| interfaceAddress | string，可省略 | 兼容字段。仅上游事件在存在有效发布配置时返回，值为当前发布地址的协议、主机、端口和路径。报表展示的实际调用地址从快照接口读取 |
| cacheResult、errorCode、errorMessage | string 或 null | 缓存结果、错误码、采集到的错误信息。上游响应中配置的错误信息字段原样保存和返回，字段缺失时使用引擎生成的提示 |

下游事件地址示例为 `{"kind":"DOWNSTREAM","phase":"FINISH","interfaceAddress":"https://downstream.example/api/query"}`，这里只展示相关字段。

外部节点示例 `{"kind":"WORKFLOW","phase":"FINISH","nodeId":"customer-review","nodeName":"前置核验工作流","attemptId":"qa-workflow","agentVersion":"v1","startedAt":"2026-12-14 23:59:58.100","occurredAt":"2026-12-15 00:00:00.100","snapshotDate":"2026-12-14","httpStatus":200}`。

规则失败示例为 `{"kind":"RULE_LOOKUP","phase":"FINISH","outcome":"FAILURE","interfaceId":"customer_assets","ruleId":"customer_assets_0001","queryIndex":1,"errorMessage":"规则不存在于已启用的发布版本"}`。RULE_LOOKUP 对应调用前的规则查找，RULE_PARSE 对应准备规则字段或请求参数时的失败。规则事件的 occurredAt 为实际记录的失败时间，上游调用和响应转换错误沿用现有事件口径。历史批次缺少规则失败事件时，仍可通过已有的 HTTP 响应快照查看可用的原始原因。

`httpStatus` 表示监控端观察到的 HTTP 状态码。`writeOutcome` 表示批量响应在服务端的写出终态。比如业务错误以 HTTP 200 信封发送完成时为 `200 / WRITTEN`，服务端发送完 HTTP 400 校验失败响应时为 `400 / WRITTEN`，提交 HTTP 200 状态后写正文报错时为 `200 / WRITE_ERROR`。业务结果单独由 `businessOutcome` 表示。

链路列表和详情接口沿用 HTTP 200 业务信封。校验失败返回业务错误 10000，明细表或配置库读取失败返回 10006。允许明细迟到。业务成功与 HTTP 写出异常可以同时出现。

## POST /api/v1/interface-monitor/traces/payload

复用接口监控访问权限，按日分区按需读取指定节点的两个方向。引擎节点使用批次开始日，工作流、模块或服务使用详情返回的 `snapshotDate`。跨日响应仍使用对应节点请求快照所在的日期。

详情中 `kind=MODULE` 的模块属于工作流调用。点击模块时，使用 `nodeKind=WORKFLOW`、本批次的 `batchId`、模块自身的 `attemptId` 和 `batchDate=snapshotDate` 查询本次调用的请求与响应，不使用父调用的 ID。

| 参数 | 类型 | 必填及校验 |
| --- | --- | --- |
| `batchDate` | string | 必填，快照分区日期，格式 `yyyy-MM-dd` |
| `batchId` | string | 必填，批次 ID，最多 256 字符 |
| `nodeKind` | string | 必填，`HTTP`、`DOWNSTREAM`、`UPSTREAM`、`WORKFLOW` 或 `SERVICE`；传 `DOWNSTREAM` 时兼容读取历史 `UPSTREAM` 正文 |
| `attemptId` | string | 必填，最多 256 字符。使用详情事件的 `attemptId`。历史 `HTTP` 事件缺少独立 ID 时传 `batchId`。 |

`data` 为 HTTP 快照数组，按 `direction` 排序，暂无快照记录时返回空数组。请求行和响应行独立发布，可先后到达。HTTP 请求节点展示批次请求头、响应头和正文，下游调用节点另展示该次尝试的实际请求地址。HTTP 入口、HTTP 响应及缓存节点不读取快照。

点击配置接口时，页面保留配置执行的缓存结果，按 `executionId` 关联下游调用，默认读取最后一次尝试的快照，可切换其他尝试。请求使用 `nodeKind=DOWNSTREAM` 和该次下游调用的 `attemptId`，日期沿用该调用的快照分区。没有下游调用记录时不发起快照请求，不能用配置接口的 `executionId` 替代下游 `attemptId`。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `direction` | string | `REQUEST` 或 `RESPONSE` |
| `bodyStatus` | string | `CAPTURED`、`EMPTY`、`NOT_RECEIVED`、`NOT_CAPTURED` 或 `INCOMPLETE` |
| `contentType` | string 或 null | 已采集的正文媒体类型及字符编码 |
| `byteCount` | integer 或 null | 有正文时为 UTF-8 文本的字节数，空正文为 0。正文不可用时为已知的原始字节数或 null |
| `body` | string 或 null | 完整纯文本，空正文为 `""`，正文不可用时为 null。历史 Base64 行在解码后为有效 UTF-8 且符合记录字节数时返回解码文本 |
| `requestUrl` | string 或 null | 请求行的实际 URL，保留查询串。响应行或历史未采集时为 null |
| `requestHeaders` | object 或 null | 请求行采集到的头部，键为头部名称，值为字符串数组。空对象表示采集到零个头部，null 表示无采集值 |
| `responseHeaders` | object 或 null | 响应行采集到的头部，字段结构同请求头。收到头部后正文读取失败时仍有头部数据。未收到响应时为 null，可结合 `bodyStatus=NOT_RECEIVED` 区分 |

报表在只改变空白时向正文添加 JSON 缩进，其他情况展示原文。请求头、响应头、请求体和响应体分别提供复制入口。头部按每行一个 `名称: 值` 复制，保留同名头部的多个值。正文复制接口返回的完整文本。

请求示例 `{"batchDate":"2026-12-02","batchId":"B001","nodeKind":"HTTP","attemptId":"B001"}`。

工作流请求示例 `{"batchDate":"2026-12-14","batchId":"external-trace-qa-a","nodeKind":"WORKFLOW","attemptId":"qa-workflow"}`。联调数据见 [外部链路本地样例](../database/clickhouse-monitor-external-trace-local-seed.sql)。

响应示例 `{"code":200,"message":"成功","success":true,"data":[{"direction":"REQUEST","bodyStatus":"CAPTURED","contentType":"application/json","byteCount":2,"body":"{}","requestUrl":"https://engine.example/batch-query?source=report","requestHeaders":{"Content-Type":["application/json"]},"responseHeaders":null},{"direction":"RESPONSE","bodyStatus":"INCOMPLETE","contentType":"application/json","byteCount":null,"body":null,"requestUrl":null,"requestHeaders":null,"responseHeaders":{"Content-Type":["application/json"],"X-Example":["a","b"]}}]}`。

格式和参数校验失败返回业务错误 10000。正文表读取失败返回 10006。正文过期以相同日期和键查询时表现为无记录。

### 请求链路采集与发布

批量 Filter 分配批次 ID，Controller 补充专家和业务结果，Servlet 异步终态记录 HTTP 状态、写出结果和总耗时。新版批次事件以 `latencyScope=HTTP` 指明计时口径。链路查询和采集只使用 HTTP、接口执行及上游尝试事件。

部署时先应用 api-config 的 `sql/clickhouse/interface_monitor_request_trace.sql`，同步本地表及 `_all` 查询表，再应用对应 Flink 映射并核对 Kafka 源表、各 sink 字段。阶段事件表须包含 `schema_version`、`bbk_id`、`source` 和 `started_at`。旧记录缺少开始时间时，开始事件取自身时间，终态按事件时间减去已知耗时估算。依次发布引擎和查询端，刷新受影响的分钟。旧分钟记录保留计数，其耗时分布通过 `http_latency_only` 排除。

同一 HTTP 请求（按 attemptId 区分）结束时，查找失败和解析失败各自有明细才发布一次，最多两条。每类首个失败时间作为汇总事件的 occurredAt，errorCode 为 `RULE_FAILURE_ITEMS`，errorMessage 为 JSON 数组字符串。每项保存 interfaceId（可空）、ruleId、queryIndex（从 1 开始）、occurredAt（北京时间，毫秒）和 errorMessage。重复规则按查询项保留。例：

```json
{"eventType":"RULE_LOOKUP_FAILED","errorCode":"RULE_FAILURE_ITEMS","errorMessage":"[{\"interfaceId\":\"customer_assets\",\"ruleId\":\"customer_assets_0001\",\"queryIndex\":1,\"occurredAt\":\"2026-12-17 10:00:00.001\",\"errorMessage\":\"规则不存在于已启用的发布版本\"}]"}
```

示例仅列出汇总相关字段。沿用已有 Flink 映射和表结构。先部署智拓详情读取端，再切换引擎。详情按项返回，eventId 为汇总事件 ID 拼接 `-` 和从 1 开始的数组序号，单项失败原因仍在 errorMessage，历史单条事件保持原样。汇总标记不作为单项错误码返回。

历史单条规则失败采集要求 Flink Kafka 源定义增加可空的 `ruleId STRING`、`queryIndex INT`，批次事件 sink 对应增加 `interface_id`、`rule_id`、`query_index`。批次事件的 `RULE_LOOKUP_FAILED`、`RULE_PARSE_FAILED` 仅用于详情，批次统计继续按 START 和 FINISH 计算。

首次初始化执行 [正文建表脚本](../database/clickhouse-monitor-payload.sql)。已使用纯文本正文表的环境，先暂停 Flink 正文作业并记录恢复位点，确认分布式表无待发送数据，再替换集群名并在相关 ClickHouse 节点执行 [移除正文摘要的迁移脚本](../database/clickhouse-monitor-payload-remove-sha256.sql)。迁移保留本地表的正文，重建分布式查询表时正文查询会短暂中断。`CAPTURED` 行仍须满足 UTF-8 正文的字节数等于 `byte_count`。

仍使用旧版分片正文表的环境，若已确认可以清除历史正文，可暂停 Flink 正文作业后执行 [正文表重建清理脚本](../database/clickhouse-monitor-payload-rebuild-drop.sql)，再执行正文建表脚本。

更新 Flink 1.12 正文作业时，Kafka 源表声明可空字符串 `body` 和字符串 `bodyFormat`。从源表定义、目标表定义和写入映射中移除 `sha256`，保留 `byteCount` 到 `byte_count` 的映射，再从记录的位点恢复作业。新版引擎每个节点的请求与响应各发送一条 `bodyFormat=TEXT` 的消息，消息省略 `sha256`。详情接口继续通过 `body` 返回正文。

为已有快照表增加 URL 和头部时，先在相关 ClickHouse 节点执行 [HTTP 元数据迁移](../database/clickhouse-monitor-payload-http-metadata.sql)，再更新 Flink Kafka 源表的三个可空 `STRING` 字段 `requestUrl`、`requestHeaders`、`responseHeaders`，以及下游同名下划线列和写入映射。两个头部字段是 JSON 对象文本，保留名称和多个原始值。旧消息对应字段为空。完成映射后发布引擎、报表后端和前端。

## 技能运行监控 · 错误类型配置

上线前在报表 MySQL 库执行[建表脚本](../database/mysql-monitor-error-type.sql)。下列接口均为 POST，路径前缀为 `/api/v1/interface-monitor/error-types`，JSON 请求。HTTP 200，响应均含必填 `code`（整数）、`message`（字符串）、`success`（布尔）及可空 `data`。校验失败示例 `{"code":10000,"message":"正则表达式无效，请检查 RE2 语法","success":false,"data":null}`。数据库不可用返回 10006。

| 路径后缀 | 请求 | 成功 data |
|---|---|---|
| /list | 空对象 | 非空数组，含停用规则，按优先级、ID 升序，未配置时为 [] |
| /save | 下表配置字段 | 非空字符串 ID。保存前校验正则，停用规则同样校验 |
| /delete | 仅 id，必填非空 | null，删除不改变历史分类 |
| /check | expression 必填，sample 可选 | 非空布尔值，true 表示命中。无样例时仅校验语法，成功返回 false。不保存样例 |

| 字段 | 类型 | 约束 |
|---|---|---|
| id | string | 16 位小写十六进制。新增省略或 null，编辑和删除必填。列表项必返非空 |
| name | string | 必填，1–64 字符，去首尾空白后非空且唯一，不能为“未分类” |
| expression | string | 必填，非空白，最多 512 字符，RE2 正则，不带分隔符 |
| priority | integer | 必填，1–2147483647，数值越小优先级越高 |
| enabled | boolean | 必填，true 表示启用，供入库前分类使用 |
| sample | string | 仅 /check，允许 null，最多 4096 字符 |

列表项包含 id、name、expression、priority、enabled，均非空。参数不合法、名称冲突、编辑或删除不存在的记录返回 10000。

```text
POST /api/v1/interface-monitor/error-types/save
{"name":"请求超时","expression":"(?i)timeout|超时","priority":1,"enabled":true}
{"code":200,"message":"成功","success":true,"data":"32c5ce271084ed87"}

POST /api/v1/interface-monitor/error-types/list
{}
{"code":200,"message":"成功","success":true,"data":[{"id":"32c5ce271084ed87","name":"请求超时","expression":"(?i)timeout|超时","priority":1,"enabled":true}]}

POST /api/v1/interface-monitor/error-types/check
{"expression":"(?i)timeout|超时","sample":"请求超时"}
{"code":200,"message":"成功","success":true,"data":true}

POST /api/v1/interface-monitor/error-types/delete
{"id":"32c5ce271084ed87"}
{"code":200,"message":"成功","success":true,"data":null}
```

## POST /api/v1/interface-monitor/skill-runtime

「结果分布」仅对 FAILURE 分组。入库前将分类名称写入最终入口工作流 FINISH 的 `failure_kind`，汇总时去除首尾空白并保留大小写，缺失或空白统一归入“未分类”。非空历史值（包括 BUSINESS）原样分组。汇总不读取规则、不匹配错误信息、不回退到错误码。规则变更不影响已入库任务。

**`detail` 明细与 `raw` 回源模式** 请求、响应结构和错误码不变。所有视图按每个子任务最早的有效 LIST 或 PLAN 开始时间匹配 `[startTime, endTime)`，按完整子任务计算结果。查询边界不截断关联事件，模块跟随所属报告。相同数据版本下，只要同一子任务入选，其结果和耗时一致。新事件入库并完成补算后历史值可能修正。默认兼容模式 `legacy` 仍按查询结束加 `app.monitor.trace-finish-window-minutes`（默认 10 分钟）读取。

例如查询上海时间 10:00 至 10:10，10:00 开始、10:05 入口成功、10:30 最后一个关联服务结束，且无更早节点，切换后该任务 `elapsedMs` 为 `1800000`，入口状态仍为成功。10:10 开始的另一份报告不计入。

JSON 请求，遵循本文件通用响应信封。业务口径见[技能运行埋点与统计规范](standards/skill-telemetry.md)和[技能运行设计](skill-runtime.md)。由入口工作流确定子任务，按工作流 `task_type` 区分初筛+精筛（LIST）、个人报告（PLAN）和模块（MODULE）。仅 traceId、agentId、batchId 三项均非空且逐项相同的节点共同决定子任务耗时。所有视图仅纳入正式子任务。事件 `source` 先将 NULL 转为空串，去除首尾空格并转大写，处理后为 PROD 或空串时按正式处理，切换后完整批次中同一子任务任一节点为 DEBUG 时整组排除。例如 PLAN 为 PROD、服务为 DEBUG 时，该方案及其全部模块不参与统计或明细。模块随所属个人报告计入趋势，不单独计为子任务。时间按上海时区，开始包含，结束不包含。

| 请求字段 | 类型和可空性 | 校验及语义 |
|---|---|---|
| startTime、endTime | string 必填非空 | yyyy-MM-dd HH:mm:ss.SSS，开始早于结束，最近六个自然月内，结束最晚明日零点 |
| view | string 必填 | SUMMARY 汇总、SLOW 专家耗时排行（最多 8 位，每位最多 5 条）、MODULE 按方案和完整模块编码汇总（执行次数降序，同量按 agentId、category 升序）、MAIN 主任务、TASK 单条、ROUND 主任务下的子任务（指定 taskType 时按开始时间升序，否则按工号和轮次排列）、DETAIL 方案模块 |
| page | integer 必填 | 从 1 开始。MAIN、TASK、ROUND、DETAIL 按页返回。其他视角传 1 |
| pageSize | integer 可选，不可为 null | 默认 10，仅允许 10、20、50、100，非法值返回 10000。分页视角最多返回 pageSize 条，其他视角不分页。MAIN、TASK 总行数分别取相同筛选下 SUMMARY 的 TOTAL.chains、TOTAL.requests |
| agentId、traceId | string 可空 | 精确匹配专家、链路，ROUND 和 DETAIL 必填非空 |
| sapId、batchId | string 可空 | 精确匹配工号和批次，DETAIL 必填非空 |
| bbkId | string 可空 | 省略或 null 不限制分行。一级编号匹配本行及直属下级，二级编号只匹配自身。按编号精确匹配，未匹配返回空数组 |
| taskType | string 可空 | LIST 或 PLAN，值不区分大小写。专家耗时排行的“初筛+精筛”和“个人报告”分别传 LIST、PLAN，独立查询各自的前 8 位专家，省略时合并排名 |
| status | string 可空 | SUCCESS、FAILURE、EMPTY、SKIPPED、CANCELLED，按入口最终结果过滤 |

请求示例

```json
{"view":"TASK","page":1,"pageSize":10,"startTime":"2026-12-17 00:00:00.000","endTime":"2026-12-18 00:00:00.000","bbkId":"110","taskType":"pLaN"}
```

例如上述北京分行查询也会返回北京城市副中心分行（`bbkId="111"`）和河北雄安分行（`bbkId="112"`）的任务。

成功时 data 为非空类型数组，无记录返回 []。每个元素如下。未使用的字符串、浮点字段允许为空或省略，未使用的计数为 0。

| 响应字段 | 类型 | 含义 |
|---|---|---|
| category、label | string 可空 | SUMMARY 的分类和值。TOTAL 总计、TYPE 任务类型、STATUS 最终结果（FAILURE 按 reason 拆为多行，其余逐状态统计，占比以当前筛选的 TOTAL.requests 为分母）、TREND_LIST 和 TREND_PLAN 的小时起点。MODULE 和 DETAIL 的 category 为完整 node_id，label 为埋点 node_name。同次执行优先使用 FINISH 的非空名称，其次取 START，MODULE 按 agentId 和完整编码分组并取组内一个非空模块名称 |
| traceId、agentId、agentName | string 可空 | 主任务及明细的链路、专家编号和存量名称，缺少名称时回退编号。MODULE 的 agentId、agentName 必返，分别为方案编号和专家目录名称（未匹配时返回编号）。MODULE 的 traceId、batchId 指向当前分组内单次执行最慢的模块所在链路，无有效耗时则两者均为空 |
| sapId、batchId、bbkId、bbkName | string 可空 | 工号、子任务批次及入口实际机构编号、名称，二级机构不替换为父行 |
| taskType、status、reason | string 可空 | 任务类型（统一返回大写）、最终结果、失败分类或错误码。SUMMARY 中仅 STATUS 的 FAILURE 行按错误类型分组，reason 为入库的 failure_kind 或“未分类”。任务明细仍取 failure_kind，缺失时取 error_code |
| attempt、parent | string 可空 | 子任务入口调用或模块本次独立工作流调用，方案的 parent 对应名单入口调用 |
| started、ended | string 可空 | 上海时间，毫秒精度。主任务为时间跨度，子任务为整批最早开始和最晚结束，模块为自身起止时间 |
| chains、managers、branches | int64 必返 | SUMMARY 的 TOTAL 返回去重主任务数 chains。MAIN 返回工号数 managers 和分行数 branches（缺失分行归为一组），各维度唯一时返回 sapId 或 bbkId、bbkName，多值时该维度留空。其余视角计数为 0 |
| requests、lists、plans、hits | int64 必返 | 聚合任务总数、名单数、方案数、报告命中数。单条 hits 为 0 或 1 |
| modules、moduleHits | int64 必返 | 模块数及其命中数 |
| tokenCoveredRuns | int64 可空 | SUMMARY 的 TOTAL 行必返，其他行为空或省略。筛选后名单自身或任一关联个人报告采集到 Token（含零）即覆盖一次。同一 traceId、agentId、sapId 内按报告 parentAttemptId 匹配名单入口 attemptId，每份名单最多计一次。覆盖分母为 lists，零分母展示横线。tokenSamples 仍按原样本口径统计 |
| inputTokens、outputTokens、tokenSamples | int64 必返 | 输入量、输出量、有统计的样本数。单条样本为 0 或 1，模块视角按模块计 |
| samples、p90Ms、p95Ms | int64 必返、两个 double 可空 | 有效耗时样本数，SUMMARY、MODULE 返回 P90 和 P95 毫秒，无样本时分位数为空。MAIN 不计算跨类型分位数，samples 为 0，p90Ms、p95Ms 为空或省略 |
| listP90Ms、listP95Ms、planP90Ms、planP95Ms | double 可空，可省略 | 仅 MAIN 按 traceId + agentId 分组，在当前筛选内按 LIST（初筛+精筛）、PLAN（个人报告）分别计算有效整批耗时的 P90 和 P95，单位毫秒。某类型无有效样本时对应字段为空或省略。保留 listP90Ms、listP95Ms 供旧版调用方使用 |
| moduleTotalP90Ms、moduleTotalP95Ms | double 可空，可省略 | 仅 MAIN。按 traceId + agentId 分组，计算筛选内每份 PLAN 报告模块总耗时的 P90、P95，单位毫秒。每份报告按完整子任务键合并所有有效 MODULE 起止区间，重叠只计一次，空档不计。缺起止时间或结束早于开始的区间剔除，零时长有效。整份命中或无有效区间的报告不计样本，无样本时为空或省略 |
| avgMs | double 可空 | SLOW 每条必返专家平均耗时（毫秒），其他视角为空或省略 |
| elapsedMs | double 可空 | TASK、ROUND、SLOW 返回子任务耗时（毫秒），DETAIL 返回模块自身耗时（毫秒），缺失时为空 |

按 `traceId + agentId + batchId` 唯一归属子任务。工号、分行和最终结果取自同一次入口工作流。新表按 `is_entry=1` 选择入口，多次明确入口取开始最晚的一次。没有明确入口时，仅从未提供标记的有效 LIST、PLAN 调用中取开始最早的一次，同一开始时间按 attemptId 升序。全部明确为非入口时保留任务，入口及业务结果暂空。默认 `legacy` 模式保留原父调用、报告缓存标志及结束时间选取规则。名单和方案使用不同批次，方案与其模块共用批次。切换后入选子任务的全部工作流、模块、服务、批量 HTTP 请求、接口执行及下游请求均参与计时，非工作流可缺少 task_type 和工号。缺少 agentId 的事件一律排除，不从工作流或查询参数补齐。started 取最早开始，ended 取最晚 FINISH，elapsedMs = ended − started，并行时间只计算一次。没有结束时间时耗时为空。专家耗时排行、子任务耗时分位数及趋势使用同一口径。模块明细仍取模块自身时间。

专家耗时排行仅统计专家目录中能匹配 agentId 且整批耗时非空的正式子任务。名单和方案分别按专家单次最长耗时降序取前 8 位，同耗时按 agentId 升序。每位专家按耗时降序展示前 5 次执行，执行次数、平均耗时和 P95 按该专家筛选后的全部有效样本计算。SLOW 返回按专家连续排列的明细数组，每组首条 elapsedMs 即最长耗时，组内同耗时按 traceId、sapId、batchId 升序。每条重复返回专家的 requests（int64）、avgMs 和 p95Ms（double，毫秒），均非空。无匹配专家返回空数组，校验及错误码沿用本接口约定。

SLOW 请求示例

```json
{"view":"SLOW","page":1,"taskType":"PLAN","startTime":"2026-12-17 00:00:00.000","endTime":"2026-12-18 00:00:00.000"}
```

响应 data 节选

```json
[
  {"agentId":"AG01","agentName":"财富顾问","traceId":"T01","batchId":"B02","taskType":"PLAN","elapsedMs":25000,"requests":2,"avgMs":20000,"p95Ms":25000},
  {"agentId":"AG01","agentName":"财富顾问","traceId":"T02","batchId":"B03","taskType":"PLAN","elapsedMs":15000,"requests":2,"avgMs":20000,"p95Ms":25000}
]
```

例如方案工作流从 09:00:00 到 09:00:20，模块从 09:00:02 到 09:00:18，三个字段均匹配的异步服务到 09:00:23 结束，批量 HTTP 请求到 09:00:25 结束。另有同链路同批次但专家不同或缺失的请求到 09:00:30 结束，仍只计方案耗时 25000 毫秒，模块明细为 16000 毫秒。

响应示例

```json
{"code":200,"message":"成功","success":true,"data":[{"traceId":"T01","agentId":"AG01","agentName":"资产分析","sapId":"S01","batchId":"B02","bbkId":"110","bbkName":"北京分行","attempt":"A02","parent":"A01","taskType":"PLAN","status":"SUCCESS","started":"2026-12-17 09:00:00.000","ended":"2026-12-17 09:00:00.150","chains":0,"managers":0,"branches":0,"requests":0,"lists":0,"plans":0,"hits":1,"modules":0,"moduleHits":0,"inputTokens":0,"outputTokens":0,"tokenSamples":0,"samples":0,"elapsedMs":150}]}
```

请求 `{"view":"SUMMARY","page":1,"startTime":"2026-12-17 00:00:00.000","endTime":"2026-12-18 00:00:00.000"}` 时，若两份名单均未采集 Token，仅第一份名单下的两份报告采集了 Token，data 总计行节选为 `{"category":"TOTAL","requests":4,"lists":2,"plans":2,"tokenSamples":2,"tokenCoveredRuns":1}`，展示“覆盖 1/2 次运行”。校验及错误码不变。

请求 `{"view":"MAIN","page":1,"startTime":"2026-12-17 00:00:00.000","endTime":"2026-12-18 00:00:00.000"}` 的 data 行示例片段为 `{"traceId":"T01","agentId":"AG01","listP90Ms":800,"listP95Ms":800,"planP90Ms":4200,"planP95Ms":5100,"moduleTotalP90Ms":3100,"moduleTotalP95Ms":3950}`。调用追踪先展示个人报告，再展示模块总耗时。请求参数、校验及错误码不变。

同一接口请求 `{"view":"MODULE","page":1,"startTime":"2026-12-17 00:00:00.000","endTime":"2026-12-18 00:00:00.000"}` 时，data 中的分组字段示例为 `{"agentId":"AG01","agentName":"资产分析","category":"wf_PROFILE","label":"客户画像","traceId":"T01","batchId":"B02","modules":4,"moduleHits":2}`。页面显示“资产分析.客户画像”，在已返回的分组中检索方案或模块的名称、编码。点击名称按 traceId 和 batchId 查询最慢样本所在链路，再按完整子任务键和完整模块编码定位。多次执行时由用户选择具体调用，MODULE 汇总不提供最慢调用 ID。取模块结束减开始的最大非负毫秒数，同耗时依次按开始时间、traceId、batchId 降序取首条。请求参数和错误码不变。

请求 `{"view":"SUMMARY","page":1,"startTime":"2026-12-17 00:00:00.000","endTime":"2026-12-18 00:00:00.000"}` 时，失败分组响应片段示例为 `[{"category":"STATUS","label":"FAILURE","reason":"请求超时","requests":2},{"category":"STATUS","label":"FAILURE","reason":"未分类","requests":1}]`。这两行合计 3 个失败子任务，不另返回失败总计行。

校验失败为 10000，监控数据源不可用为 10006，其他异常沿用通用错误码。无模拟数据回退。

### 链路详情增量

上述 POST /api/v1/interface-monitor/traces/detail 输入及错误码不变。埋点 `task_type` 不区分大小写，返回的 `taskType` 统一为大写或空字符串。模块事件返回 `kind=MODULE`、`taskType=MODULE`，每次模块执行使用本次独立的工作流 attemptId，parentAttemptId 为实际父调用 ID。同一次模块调用不额外生成 PLAN 事件。可空字段 taskType（string，LIST、PLAN、MODULE 或空字符串）及 tokens（int64，START 输入、FINISH 输出）随事件返回。工作流 FINISH 的 cacheResult 取末节点 outputData.cacheHit，`true` 对应 HIT，`false` 对应 MISS，其余值或缺失时为空字符串。技能入口允许 EMPTY、SKIPPED，技术链路按正常结束处理，业务分开计数。模块不参与技术链路统计，无独立正文。

模块的 `nodeId` 由 Flink 按 `${工作流ID}_${请求体中的模块ID}` 拼接。工作流定义 ID 取 metadataKey，模块 ID 取本次请求体的 moduleConfig.agentId。不同模块可使用同一工作流定义。重复执行同一模块时完整 nodeId 不变，attemptId 不同。执行链路直接显示模块埋点的 `nodeName`，优先取 FINISH，其次取 START，均无名称时显示完整 `nodeId`，不使用工作流配置名称。

事件片段示例 `{"eventId":"M1-FINISH","batchId":"B02","traceId":"T01","kind":"MODULE","attemptId":"A03","parentAttemptId":"A02","nodeId":"wf-customer-review_PROFILE","nodeName":"客户画像","taskType":"MODULE","phase":"FINISH","outcome":"SUCCESS","cacheResult":"MISS","tokens":300,"occurredAt":"2026-12-17 09:00:01.000"}`。
