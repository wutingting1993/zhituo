# 技能运行埋点与统计规范

本规范适用于报表后端的技能运行采集、查询、统计和展示。开发前先判断需求涉及的对象和指标。技术链路追踪、批量接口监控有各自的统计粒度，不能直接套用其分组规则计算技能子任务。

## 1. 识别任务和执行节点

**子任务唯一键为 `traceId + agentId + batchId`。** 三个字段必须齐全且逐项相等。工作流、模块、服务、批量 HTTP、接口执行和下游请求均须遵守。缺少任一字段的事件不参与技能子任务计时。即使当前只查一位专家，也不能从其他事件或查询条件补填缺失的 `agentId`。

| 对象 | 识别依据 | 归属规则 |
|---|---|---|
| 主任务 | `traceId + agentId` | 同一主任务可以有多位客户经理、多轮名单和多份个人报告 |
| 名单、个人报告 | `traceId + agentId + batchId` | 同一主任务内名单与方案分别使用不同批次，每份报告独立成批。同一键只计一个子任务 |
| 工作流执行 | 子任务键、`attemptId` | 一次执行的开始与结束共用调用 ID，业务重试使用新 ID |
| 模块执行 | 子任务键、本次工作流调用的 `attemptId` | 每次模块执行调用一次工作流，使用独立调用 ID。模块与方案同批，按完整 `nodeId` 识别模块类型。个人报告模块按 `agentId + 完整 nodeId` 分组，方案名称取专家目录，同名不同编号的方案分别统计。跳转链路按组内单次模块执行的最大非负耗时选择，保持同一次执行的 traceId 和 batchId |
| 阶段事件 | `eventId` | 同一次执行的 START 和 FINISH 分别有独立事件 ID，重发保持 ID 和时间不变 |

- `traceId` 表示链路，`agentId` 表示专家，`batchId` 表示一次子任务。异步提交、服务调用及批量请求均需传递这三个值。
- `sapId` 是客户经理工号，保留前导零。`bbkId` 是入口工作流的实际机构编号。一级分行筛选包含本行和直属二级机构，二级机构编号仅匹配自身。分行去重与明细展示均按实际机构。两者用于归属和筛选，不加入子任务唯一键。
- `parentAttemptId` 指向直接调用方。方案入口通过它关联同一主任务、同一工号下的名单入口 `attemptId`，允许跨批。多轮名单按调用 ID 区分，禁止靠时间先后推断。
- `nodeId` 表示工作流定义、模块编码或服务操作，`nodeName` 用于展示。引擎内部接口执行使用 `executionId` 标识。

## 2. 识别埋点类型

查询时对环境、节点类型、任务类型、事件阶段、执行结果、失败类型（结果分布的已入库分类名称除外）和缓存结果等枚举先去除首尾空格，再按大写值匹配、去重和统计。例如 ` hit ` 计为 `HIT`，` finish ` 计为 `FINISH`。该规则不改变子任务键、调用 ID、模块编码和错误码的匹配规则。

### 正式与调试

`T1.debug IS FALSE` 排除工厂工作流自身的调试日志，与业务 `source` 独立。事件表的 `source` 只区分业务运行环境，独立于业务渠道和技能表的 `source_id`。同一次调用的 START 和 FINISH 传递相同值。

| 上报 source | 入库值 | 环境 |
|---|---|---|
| `DEBUG` | `DEBUG` | 调试 |
| `PROD` | `PROD` | 正式 |
| 空字符串、NULL 或未上报 | 技能工作流两个来源均为空时写 `PROD`，其他事件的空串也按正式处理 | 正式 |

- 技能运行只统计正式子任务。查询时按 `upper(trimBoth(ifNull(source, '')))` 识别环境。`PROD` 和空串按正式处理，`DEBUG` 按调试处理。读取窗口内，同一 `traceId + agentId + batchId` 的任一节点标记 DEBUG，整个子任务从请求量、结果、耗时、Token、缓存、趋势、排行和明细中排除。不能只删除调试节点后保留该子任务。其他专家和其他批次独立判断。
- 技术链路沿用 `traceId + batchId` 分组。任一节点为 DEBUG，整条链路返回 DEBUG，其余返回 PROD。批量 HTTP 事件表没有 source 字段，不能覆盖其他节点的调试标志。仅有 HTTP 事件时按正式处理。
- 技术链路的 `chainType` 独立于环境和执行结果。在同一分组的读取窗口内，按 WORKFLOW 的 `task_type` 判断 LIST 和 PLAN 是否存在。仅有其一时返回对应类型，两者都有为 MIXED，两者都没有为 UNKNOWN。MODULE、服务和 HTTP 等节点不决定类型。按类型筛选须在链路聚合后进行，多选匹配任一选中类型，未选时不限类型。LIST 和 PLAN 同时选中不自动包含 MIXED。筛选不改变技能子任务的三字段唯一键。

例如，同一技能子任务的 PLAN 为 PROD，服务为空，模块为 DEBUG，该子任务整体排除。若模块也为空，则按正式统计。

### 技术节点与业务角色

`metric_scope` 描述技术节点，`task_type` 描述工作流的业务角色。任务类型按大写归一。一个批次至少需要一条有效 LIST 或 PLAN 工作流才能形成子任务。模块及非工作流不能单独形成子任务。

| 节点 | 技术类型 | task_type | 统计范围 |
|---|---|---|---|
| 名单入口、初筛、精筛及其他名单工作流 | WORKFLOW | LIST | 名单耗时、名单 Token |
| 个人报告入口及其他非模块工作流 | WORKFLOW | PLAN | 方案耗时，入口提供报告缓存结果 |
| 个人报告的有效模块 | WORKFLOW | MODULE | 方案耗时、模块自身指标、方案 Token |
| 服务调用 | SERVICE | 空 | 所属子任务耗时 |
| 批量 HTTP 请求 | 独立批量事件表 | 无需该字段 | 所属子任务耗时 |
| 配置接口执行 | EXECUTION | 空 | 所属子任务耗时 |
| 下游 HTTP 请求 | DOWNSTREAM，历史值 UPSTREAM | 空 | 所属子任务耗时 |

同一方案子任务中，报告入口和非模块工作流写 PLAN，模块工作流只写 MODULE。每次模块执行仅产生一对 MODULE 的 START 和 FINISH，不为同一次执行再写 PLAN。不同模块可以使用同一个工作流定义，但每次调用都有自己的 `attemptId`，`parentAttemptId` 指向实际直接调用方。

### 模块编码与执行次数

工作流定义 ID 取工厂日志 `metadataKey`，模块 ID 取本次请求体 `$.moduleConfig.agentId`，模块名称取 `$.moduleConfig.agentNm`。两者均必填。Flink 仅对 MODULE 拼接一次，入库的 `node_id` 和接口返回的 `nodeId` 为 `${工作流ID}_${请求体中的模块ID}`。保留原始大小写和下划线，按完整值分组，禁止拆分后猜测 ID。

| 工作流定义 ID | 请求体 moduleConfig.agentId | attemptId | 入库 node_id |
|---|---|---|---|
| wf_report | PROFILE | A11 | wf_report_PROFILE |
| wf_report | ASSET | A12 | wf_report_ASSET |
| wf_report | PROFILE | A13 | wf_report_PROFILE |

上例共有一个工作流定义、两种模块、三次模块执行。PROFILE 请求数为 2，ASSET 为 1。每次调用的两个阶段共用自己的调用 ID 和完整编码。重发原消息不增加执行次数。

## 3. 采集与入库

| 数据来源 | 写入或读取位置 | 边界 |
|---|---|---|
| 工厂工作流完成消息 | Flink 展开后写入事件表，查询 `interface_monitor_event_all` | 工作流透传运行环境，工号和调用 ID 必填，模块另需非空编码 |
| 服务、接口执行、下游请求 | `interface_monitor_event_all` | 匹配完整子任务键后补充起止时间，不要求工号或任务类型 |
| 批量 HTTP | `interface_monitor_batch_event_all` | 使用 START、FINISH 的发生时间，同一批次可以有多个 HTTP 请求 |
| 请求和响应正文 | `interface_monitor_payload` | 用于追踪详情，不参与技能指标计算 |

一条工作流完成消息生成 START 和 FINISH。两个阶段的 `agent_version` 均取请求体的 agentVersion，空白时从第二节点输出补充。技能工作流的 `occurred_date` 和正文 `batch_date` 均取本次调用的开始日，跨日仍同日归档。FINISH 的 `occurred_at` 保留实际结束时间。模块的时间、Token、结果和缓存取自该次模块工作流调用。整份报告命中时不执行模块，也不生成模块事件。没有产生完成日志的工作流在这条采集流中不可见。

| 字段 | START | FINISH |
|---|---|---|
| `occurred_at` | 实际开始 | 实际结束 |
| `started_at` | 实际开始 | 同一次执行的开始 |
| `tokens` | 输入 Token | 输出 Token |
| `elapsed_millis` | 空 | 节点自身耗时 |
| `outcome`、`failure_kind`、`error_code`、`error_message` | 未填 | 结果及适用的失败信息 |
| `cache_result` | 空 | 末节点 outputData.cacheHit 为 `true` 写 HIT，为 `false` 写 MISS，缺失、NULL 和其他值写空字符串 |

事件表按事件 ID 稳定分片，查询使用 FINAL 去重。业务重试和重复投递须分开处理。

## 4. 计算指标

### 耗时与时间窗口

1. 先按上海时间，用最早的 LIST 或 PLAN 工作流开始时间筛选子任务，开始包含、结束不包含。后端读取事件至查询结束时间加 `app.monitor.trace-finish-window-minutes`，默认延长 10 分钟。超出读取窗口的异步终态不参与本次统计。
2. 在普通事件表和批量事件表分别校验三个键，再按相同的三个键归并。普通节点使用 `started_at` 和 FINISH 的 `occurred_at`，批量 HTTP 使用 START、FINISH 的 `occurred_at`。
3. **名单和方案整体耗时 = 所有匹配节点最晚结束时间 − 最早开始时间。** 包含模块、异步调用、重试间隔和等待时间。并行重叠只计算一次。不累加节点耗时，不用模块跨度代替整份报告。没有终态时耗时为空。
4. 调用追踪按主任务（traceId + agentId）展示最早开始和最晚结束时间。任务耗时按筛选后的 LIST、PLAN 分别计算整批耗时 P90、P95，排除空耗时，不计算跨类型分位数或主任务整体耗时。模块明细、模块 P90/P95 只使用各模块自身起止时间。子任务 P90/P95、小时趋势和专家耗时排行使用整批耗时，趋势按整批开始小时归桶。专家耗时排行仅统计专家目录中能匹配 agentId 且整批耗时非空的正式子任务。名单和方案分别按专家单次最长耗时降序取前 8 位，同耗时按 agentId 升序。每位专家按耗时降序展示前 5 次执行，执行次数、平均耗时和 P95 按该专家筛选后的全部有效样本计算。

### 结果与关联

入口工作流决定子任务结果、名单关联和报告缓存。服务或内部工作流晚结束可以延长耗时，不能据此认定它是业务入口。

公司脚本通过 `api_workflow.workflow_type` 识别业务类型，没有独立的 `isEntry` 字段。如果多个 PLAN 调用均明确返回 cacheHit，它们都会成为入口候选。查询优先选择父调用为空的 LIST、终态带报告缓存标记 HIT/MISS 的 PLAN。多个候选取最后结束的调用，缺失标志时回退到最后结束的同类工作流。入口标记不完整时，异步内部调用可能被误选，联调时需核对。

结果按 SUCCESS、FAILURE、EMPTY、SKIPPED、CANCELLED 统计，每个子任务只计一次。「结果分布」仅对 FAILURE 分组。入库前将分类名称写入最终入口工作流 FINISH 的 `failure_kind`，汇总时去除首尾空白并保留大小写，缺失或空白统一归入“未分类”。非空历史值（包括 BUSINESS）原样分组。汇总不读取规则、不匹配错误信息、不回退到错误码。规则变更不影响已入库任务。任务明细仍优先用 `failure_kind`，其次用 `error_code`。

### Token 与缓存

| 指标 | 计算规则 |
|---|---|
| 名单 Token | 累加同批名单工作流自身的输入、输出，不重复包含下级工作流 |
| 个人报告 Token | 只累计有效模块的输入、输出。非模块工作流独立消耗未计入当前报告口径 |
| 总 Token | 输入加输出。空值表示未采集，零为有效值 |
| 总计卡片的 Token 覆盖 | 分母为筛选后的名单子任务数。名单自身或同一 traceId、agentId、sapId 下通过 parentAttemptId 关联名单入口 attemptId 的任一筛选内报告有 Token，即覆盖一次。零值有效，多份报告不重复计数，无匹配名单的报告不计入覆盖 |
| 报告级平均 Token | 报告总 Token ÷ 有 Token 统计的报告数 |
| 模块级平均 Token | 模块总 Token ÷ 有效模块请求数 |
| 报告级缓存命中率 | 报告命中数 ÷ 全部个人报告数 |
| 模块级缓存命中率 | 命中模块数 ÷ 有效模块请求数 |
| 平均模块数 | 有效模块请求数 ÷ 全部个人报告数 |

整份报告命中仍计一次方案请求并参与计时，不产生模块请求或模块 Token。名单不参与两级缓存命中率。分母为零时展示横线。

## 5. 归属示例与交付核对

以下为示意数据，时间为同一分钟内的秒数。所有事件的 `traceId` 均为 T01。

| agentId | batchId | 节点 | 开始 → 结束 | 归属 |
|---|---|---|---|---|
| AG01 | B01 | LIST 入口 A01 | 00 → 05 | AG01 名单 |
| AG01 | B02 | PLAN 入口 A02，父调用 A01 | 06 → 26 | AG01 方案 |
| AG01 | B02 | MODULE wf_report_M1，调用 A04，父调用 A02 | 08 → 24 | AG01 方案内模块 |
| AG01 | B02 | SERVICE，无工号 | 12 → 29 | AG01 方案 |
| AG01 | B02 | 批量 HTTP | 15 → 31 | AG01 方案 |
| AG02 | B02 | PLAN 入口 A03 | 10 → 42 | AG02 独立方案 |
| 空 | B02 | 延迟结束的批量 HTTP | 20 → 55 | 排除 |

应得到两个主任务、三个子任务。AG01 名单 5 秒、方案 25 秒，模块 M1 自身 16 秒。AG02 方案 32 秒。只筛选 AG01 也不能把缺少专家的 HTTP 计入其方案。

交付时按需求涉及的范围核对以下事项。

- 工作流、模块、非工作流与批量事件是否全程保留三字段，查询和下钻是否隔离同链路同批次的不同专家。
- 缺少专家的记录是否排除，缺少工号的非工作流能否按完整三字段参与计时。
- PROD 和空值是否均按正式处理，混有 DEBUG 的子任务是否整体排除。
- 多轮名单、入口重试、晚结束的异步节点、整份缓存命中、不同模块使用同一工作流及同一模块多次执行是否按上述口径处理。
- 采集、SQL、接口与页面是否使用一致的字段含义和统计范围。核对清单本身不授权新增或运行测试。

相关资料见[技能运行设计与联调](../skill-runtime.md)、[事件字段与传播](../interface-monitor-external-trace-fields.md)、[技能运行接口](../interface-monitor-api.md#post-apiv1interface-monitorskill-runtime)、[Flink 投影](../../database/flink-skill-runtime.sql)和[查询实现](../../src/main/resources/clickhouse/SkillRuntimeMapper.xml)。
