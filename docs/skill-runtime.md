# 技能运行监控设计

开发及交付须遵守[技能运行埋点与统计规范](standards/skill-telemetry.md)。本文补充数据流、采集输入、发布和联调步骤。

## 数据流与边界
从工作流完成日志识别子任务，并结合整批事件计算耗时。工厂日志 aiFactoryLogs 用 metadataKey 关联启用的 api_workflow.workflow_id，取 workflow_type 区分名单、方案和模块。每次模块执行对应一次工作流调用。没有完成日志的任务在此模式下不可见。

[CK 迁移](../database/clickhouse-skill-runtime.sql) 先核对 sap_id 和既有字段，再对所有分片本地及分布式表加列。同步发布读端和 [Flink 投影](../database/flink-skill-runtime.sql)。事件和正文各自绑定一个输出，禁止双写同一工作流。回退时同步恢复原投影和读端。新统计排除没有任务类型的历史数据。v2 按有效 batch_id 分片，历史空批次按 event_id 路由。见[增量部署与恢复](skill-runtime-incremental-design.md#实施与恢复)。

## 身份与归属
技术链路追踪按 `traceId + batchId` 聚合，在现有查询中根据工作流的 LIST、PLAN 标记派生[链路类型](interface-monitor-api.md#post-apiv1interface-monitortracesquery)，无需新增 CK 列。不同专家共用同一技术链路键时，若同时出现名单和方案，链路显示混合。只有模块或缺少类型时不能推断为方案。此分类不参与下述技能运行统计。

主任务是 trace_id、agent_id。子任务唯一键为 `traceId + agentId + batchId`。同一链路内不同专家的相同批次分别统计。名单与方案分批，模块与方案同批。工号和分行取自入口工作流。每次工作流调用使用独立 attempt_id。模块调用通过 parent_attempt_id 关联直接调用方，按完整 node_id 识别模块类型。个人报告模块在子任务归属确定后按 agent_id 和完整模块 node_id 分组，独立计算执行次数、命中率、Token 和耗时分位数。展示为“专家目录名称.模块名称”，缺少名称时回退相应编号。支持按方案、模块的名称或编号检索，检索仅影响该卡片。点击名称打开筛选范围内该方案该模块单次执行耗时最长的链路，按完整子任务键和模块编码匹配调用，重复执行时由用户选择具体调用。无有效耗时不提供跳转。方案入口 parent_attempt_id 指向同 trace、专家、工号下的名单入口 attempt_id，允许跨 batch。名单入口 attempt_id 在此范围内须唯一。新表按 `is_entry=1` 选择入口，多次明确入口取开始最晚的一次。没有明确入口时，仅从未提供标记的有效 LIST、PLAN 调用中取开始最早的一次，同一开始时间按 attemptId 升序。全部明确为非入口时保留任务，入口及业务结果暂空。重试消耗保留。过滤后若父任务不在范围，保留方案及其父标识。技术链路仍按 batch 展示，MODULE 仅参与技能指标和详情展示，按实际调用关系关联。

## 采集约定
每条完成日志展开为 START 和 FINISH，分别写输入与输出 tokens。空表示未采集，零为有效数值。总量按输入加输出计算，不再存总量。工作流自身消耗不含下级。LIST 累加工作流，PLAN 只累加有效模块，禁止重复累加入口。报告命中不产生模块。工作流 FINISH 读取末节点 outputData.cacheHit，仅 `true` 写 HIT、`false` 写 MISS，其余（包括缺失和 NULL）写空字符串。START 始终留空。模块编码由 metadataKey 与请求体中的 moduleConfig.agentId 拼接。入口、内部工作流和模块的 `metric_scope` 均为 `WORKFLOW`。`task_type` 按所属任务写入，名单工作流均为 `LIST`，个人报告非模块工作流均为 `PLAN`，模块为 `MODULE`，非工作流留空。查询时对任务类型、节点类型、事件阶段、执行结果、失败类型和缓存结果去除首尾空格并转为大写，再归并同一调用的 START 和 FINISH。带空格或大小写不同的 HIT、MISS 使用相同的入口选择和命中统计规则。

## 查询与展示
**明细与 v2 回源模式** 按子任务内最早的有效 LIST 或 PLAN 工作流开始时间筛选（上海时间，左闭右开）。入选后使用完整批次，包含筛选开始前的关联服务和结束后的异步终态。兼容模式仍按查询结束加默认 10 分钟截取，见[明细设计](skill-runtime-detail-design.md)。CK 先归并执行，再归并子任务，再做主任务分页或按类型、时间、最终结果和专家耗时排行聚合。分行下拉框仅列总行及一级分行。各视图在子任务归并后按入口机构筛选，一级编号匹配本行和直属下级，二级编号只匹配自身。列表展示实际机构名称，主任务按实际机构编号去重。任务事件由 ClickHouse 聚合。页面按时间、分行、专家、任务类型和状态筛选，下钻按工号及链路标识精确定位，不取客户信息。主任务展开按工号、名单轮次、名单先于方案排序。明细可定位模块。趋势与专家耗时排行按当前过滤结果。专家耗时排行仅统计专家目录中能匹配 agentId 且整批耗时非空的正式子任务。名单和方案分别按专家单次最长耗时降序取前 8 位，同耗时按 agentId 升序。每位专家按耗时降序展示前 5 次执行，执行次数、平均耗时和 P95 按该专家筛选后的全部有效样本计算。默认折叠，展开后展示工号、分行、执行结果、批次 ID 和耗时。点击任务按原查询范围和完整子任务键打开[执行诊断](skill-runtime-diagnosis.md)，通过异常概览定位到完整技术链路，也可转到同专家和同接口统计。

仅统计正式子任务。运行环境优先取 input.source，空白时回退到第二节点输出的 source。两处均为空时按正式写入 PROD。查询时对事件表的 `source` 使用 `upper(trimBoth(ifNull(source, '')))`，兼容 `PROD `、` debug ` 等历史值。明细切换后，完整批次内同一子任务键下任一节点为 DEBUG，整组排除，包括仅服务或模块标记为调试的情况。批量 HTTP 事件无该字段，单独不能触发调试判定。

按 trace_id、agent_id、batch_id 严格匹配并合并工作流、模块、服务、接口执行、下游请求和批量 HTTP 请求。批量请求从 interface_monitor_batch_event_all 取 START、FINISH 的 occurred_at，其他节点从 interface_monitor_event_all 取 started_at 和 FINISH 的 occurred_at。名单和个人报告均取整批最晚结束减最早开始，包含重试间隔及异步调用，重叠区间只计一次。缺少 agent_id 的事件一律排除，无论能否从同批工作流推断专家。三个键齐全的非工作流即使缺少 task_type 或 sap_id 也参与计时，不改变结果、缓存、Token 或子任务数。模块明细只取模块本身的起止时间。

「结果分布」仅对 FAILURE 分组。入库前将分类名称写入最终入口工作流 FINISH 的 `failure_kind`，汇总时去除首尾空白并保留大小写，缺失或空白统一归入“未分类”。非空历史值（包括 BUSINESS）原样分组。汇总不读取规则、不匹配错误信息、不回退到错误码。规则变更不影响已入库任务。从「技能运行监控」页签栏右侧的「错误类型配置」按钮打开单个抽屉，左侧选择类型，右侧新增、编辑、校验、启停或删除规则。规则校验、试匹配和保存前校验均调用同一 ClickHouse 引擎。

总计的运行任务总数取名单数 lists。总 Token 下方展示 tokenCoveredRuns / lists，分母为零时展示横线。先按完整子任务键归并并应用筛选，再按链路、专家、工号及名单入口调用 ID 关联报告的父调用 ID。名单或任一关联报告采集到 Token（含零）即覆盖该次运行，仅对名单行计一次。未匹配名单的报告仍按原口径计入 Token 总量。

按有效耗时样本计算 P90 和 P95，单次任务和模块展示实际耗时。主任务耗时取任务时间跨度。报告命中数除以所有 PLAN 数，模块命中数除以有效模块数，平均模块数以全部 PLAN 为分母。报告平均 Token 分母为有效消耗报告数，模块平均分母为全部有效模块数。分母零显示横线。EMPTY、SKIPPED 保留业务结果，技术统计按正常结束处理，取消独立。结果分布按当前筛选下的全部子任务统计各终态数量和占比，失败按入库时确定的错误类型分组。每个失败任务只计入一个原因，不再叠加失败总数。个人报告卡片分别展示报告级与模块级缓存命中率及进度，底部并列展示两级平均 Token。

## 发布核对
两位经理各执行一次名单和十个方案，应得一条主任务、22 个子任务。若五份报告命中，其余各四模块且十二模块命中，应为 25% 和 20%。验证重复投递、同工号多轮、跨日、空结果、跳过、重试、不同模块共用工作流定义且调用 ID 各自独立、同一模块多次执行、MODULE 无重复 PLAN、技术链路计数不变。上线前用代表性数据 EXPLAIN 并核对分区裁剪、峰值内存、延迟和分片去重。无实库时不能认定性能达标。

## 交付边界与联调顺序

[公司工作流 SQL](../database/flink-skill-runtime.sql) 的四段 SELECT 分别配置为平台转换，按注释设置结果表名。以下记录当前脚本实现，指标要求见[埋点规范](standards/skill-telemetry.md)。

| 结果表 | 输入与处理 |
|---|---|
| filtered | aiFactoryLogs 以 T1 关联 api_workflow，按启用状态、工厂工作流调试标志 T1.debug 和 applicationId 筛选。T1.debug 与业务 source 独立。取 input、output、metadataKey、metadataName、inTime、outTime、错误信息及 Token |
| events | 从 input 和第二节点输出补充关联字段。模块 ID 和名称取 input.moduleConfig.agentId、agentNm。取末节点 outputData 与 status，透传 task_type、inputToken、outputToken、usedTokens |
| interface_monitor_event | START、FINISH 均透传 agent_version，并按 inTime 的日期归档。START 写 inputToken，FINISH 写 outputToken。usedTokens 不单独入库。状态取末节点，缓存取末节点 outputData.cacheHit |
| interface_monitor_payload | REQUEST 记录 input，RESPONSE 记录末节点 outputData，按调用开始日期归档 |

按项目表结构配置 Sink 时需显式指定列映射，不能按整表位置写入。

| 目标表 | 工作流字段映射与读取 |
|---|---|
| interface_monitor_event_all | START、FINISH 的第 26 列均为 agent_version，详情返回 agentVersion。工作流不使用 execution_id、interface_id，按空串处理，http_status 可空。部署表 occurred_date 为普通 Date 时按开始日写入。本机表为 MATERIALIZED toDate(occurred_at)，应从写入列中排除，跨日分区行为与部署设计不同 |
| interface_monitor_payload_all | 详情按 batch_date、batch_id、node_kind、attempt_id 查询，direction 区分请求和响应。当前脚本额外输出的 schema_version、bbk_id、agent_id、parent_attempt_id、sap_id、source、node_name 不在项目正文表中。execution_id、content_type、request_url、request_headers、response_headers 可空，工作流无对应值时使用 NULL |

例如 T1、AG1、工号 001 的名单 B1 入口调用 A1 产生方案 B2，方案入口 A2 的 parentAttemptId 为 A1。A2 调用同一个工作流定义 wf_report 两次，分别执行 PROFILE 和 ASSET，调用 ID 为 A3、A4，父调用均为 A2。两次调用分别生成 wf_report_PROFILE 和 wf_report_ASSET。四条完成消息生成八条 WORKFLOW 事件，其中 LIST、PLAN 各两条，MODULE 四条。两次模块调用只计两个模块请求，B2 仍为一个方案。发布前核对处理时间列、平台函数和两张目标表的列映射。

[接口契约](interface-monitor-api.md#post-apiv1interface-monitorskill-runtime)约定聚合与分页视角。页面先并发查询摘要、专家耗时排行、模块，再按选定视角加载追踪页。外层列表默认每页 10 条，可切换到 20、50、100 条。追踪视角展示调用链总数，单条视角展示任务总数。追踪视角保留调用起止时间，任务耗时列依次显示个人报告整批耗时和模块总耗时的 P90、P95，无有效样本显示横线。每份报告先合并同批次、同专家、同链路的有效模块运行区间，再对每份报告的并集长度计算分位数。例如模块在第 0–3、2–5、7–9 秒运行，合并后为 0–5、7–9 秒，共 7 秒。整份命中或没有有效模块区间的报告不参与第二行计算。追踪视角按主任务汇总工号与分行，多个值显示数量。展开时带 traceId、agentId 分别按 LIST、PLAN 加载名单和方案，在当前筛选内分别按开始时间升序排列。展开行的初筛+精筛、个人报告和模块均连续展示，不设分页器。单条视角的展开模块也连续展示。前端按每批 100 条依次查询并合并结果。按工号和父调用 ID 标识名单归属，选择方案再带 sapId、batchId 查询对应模块。各查询按事件日期裁剪，详情附加批次过滤。任务监控沿用链路监控的今日、昨日、本周、本月和自定义日期，限最近六个自然月，结束日包含在内，趋势按小时聚合，未落事件的小时不返回。各视角独立读取，数据持续入库时可能短暂不一致。
