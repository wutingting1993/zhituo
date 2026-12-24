# 技能运行监控设计

## 数据流与边界
仅从工作流完成日志取数。上游按入口工作流 ID 和 batchId 判断 LIST 或 PLAN，沿调用链带上类型、专家、分行、工号和渠道。按工作流 ID 与指定入参匹配有效模块白名单，依据实际执行分支输出缓存结果。一个调用可输出多个模块。同一调用同类型模块先归并，重发保持事件 ID 与时间不变。生产 ID、入参路径、白名单和分支规则需由工厂提供，不使用演示编码兜底。没有完成日志的任务在此模式下不可见。

[CK 迁移](../database/clickhouse-skill-runtime.sql) 先核对 sap_id 和既有字段，再对所有分片本地及分布式表加列。同步发布读端和 [Flink 投影](../database/flink-skill-runtime.sql)。替换原单消息事件投影，原正文投影保持，禁止双写同一工作流。回退时同步恢复原投影和读端。新统计排除没有任务类型的历史数据。按 event_id 稳定分片，同日同 ID 读 FINAL 去重。

## 身份与归属
主任务是 trace_id、agent_id。子任务再加 sap_id、batch_id。工作流再加 attempt_id，模块再加 node_id（模块类型）。方案入口 parent_attempt_id 指向同 trace、专家、工号下的名单入口 attempt_id，允许跨 batch。名单入口 attempt_id 在此范围内须唯一。按入口 ID 判断入口，不能用父 ID 为空判断方案入口。入口第一次 START 定请求时间，最后一次入口 FINISH 定结果，重试消耗保留。过滤后若父任务不在范围，保留方案及其父标识。技术链路仍按 batch 展示，MODULE 作为所属 WORKFLOW 的子节点，只参与技能指标和详情展示。

## 采集约定
每条完成日志展开为 START 和 FINISH，分别写输入与输出 tokens。空表示未采集，零为有效数值。总量按输入加输出计算，不再存总量。工作流自身消耗不含下级。LIST 累加工作流，PLAN 只累加有效模块，禁止重复累加入口。报告命中不产生模块。cache_result 仅在 PLAN 入口和模块 FINISH 写 HIT 或 MISS。工作流入口的识别由标准化输入标记，普通工作流保留原节点 ID。入口、内部工作流和模块的 `metric_scope` 均为 `WORKFLOW`。`task_type` 分别为名单入口 `LIST`、方案入口 `PLAN`、模块 `MODULE`，内部工作流留空。任务类型不区分大小写，采集和查询时统一转为大写，再按类型归并同一调用的 START 和 FINISH。

## 查询与展示
按上海时间左闭右开筛选请求，沿用链路跨日两天观察窗。CK 先归并执行，再归并子任务，再做主任务分页或按类型、时间、最终结果和慢任务聚合。分行和专家沿用现有展示映射，业务统计不读 MySQL。页面按时间、分行、专家、任务类型和状态筛选，下钻按工号及链路标识精确定位，不取客户信息。主任务展开按工号、名单轮次、名单先于方案排序。明细可定位模块。趋势与慢任务按当前过滤结果。

LIST 耗时取入口开始至最终结束。PLAN 未命中取模块最早开始至最晚结束，报告命中取入口耗时。按有效耗时样本计算 P90 和 P95，单次任务和模块展示实际耗时。主任务耗时取任务时间跨度。报告命中数除以所有 PLAN 数，模块命中数除以有效模块数，平均模块数以全部 PLAN 为分母。报告平均 Token 分母为有效消耗报告数，模块平均分母为全部有效模块数。分母零显示横线。EMPTY、SKIPPED 保留业务结果，技术统计按正常结束处理，取消独立。结果分布按当前筛选下的全部子任务统计各终态数量和占比，失败按最终入口的 failure_kind 分组，缺失时取 error_code，两者均缺失时归为“未记录原因”。每个失败任务只计入一个原因，不再叠加失败总数。个人报告卡片分别展示报告级与模块级缓存命中率及进度，底部并列展示两级平均 Token。

## 发布核对
两位经理各执行一次名单和十个方案，应得一条主任务、22 个子任务。若五份报告命中，其余各四模块且十二模块命中，应为 25% 和 20%。验证重复投递、同工号多轮、跨日、空结果、跳过、重试、模块同 attempt 不同编码、技术链路计数不变。上线前用代表性数据 EXPLAIN 并核对分区裁剪、峰值内存、延迟和分片去重。无实库时不能认定性能达标。

## 交付边界与联调顺序

单条完成消息的字段表以 [Flink SELECT](../database/flink-skill-runtime.sql) 为准。调用方在解析日志后按下表提供标准列。原工作流输入输出正文继续走原投影，本查询不读取正文。

| 字段组 | 来源、约束 |
|---|---|
| eventId、traceId、agentId、batchId、attemptId、sapId | 非空字符串，事件基准 ID 重发不变。sapId 保留前导零 |
| nodeId、nodeName、agentVersion、bbkId、channel | nodeId 为工作流定义 ID，channel 映射为 RMASSIST。版本与分行允许缺失 |
| isEntry、taskType、parentAttemptId | 入口布尔值由工作流定义和批次规则决定。子调用继承任务类型供采集分流。方案入口必须携带名单调用 ID |
| startedAt、finishedAt、elapsedMillis | 开始结束上海时间，格式 yyyy-MM-dd HH:mm:ss.SSS，耗时毫秒非负 |
| inputTokens、outputTokens | 非负长整数或空，工作流本身统计，含内部模块但不含下级工作流 |
| reportCache、outcome、failureKind、errorCode、errorMessage | 方案入口需区分 HIT 与 MISS。结果必填，失败时提供分类和错误码，非失败可空 |
| modules | 仅方案生成传有效记录。其他任务和整份缓存命中传空数组。每项带稳定独立 moduleEventId、moduleKey、moduleName、moduleStart、moduleEnd、moduleMillis、moduleInput、moduleOutput、moduleCache、moduleOutcome。时间、缓存和 Token 取模块自身值 |

例如 T1、AG1、工号 001 的名单 B1 入口调用 A1 产生方案 B2，方案入口 A2 的 parentAttemptId 为 A1。若 A2 产生两个模块，Flink 将这两条工作流完成消息拆为八条 WORKFLOW 事件，其中 LIST、PLAN 各两条，MODULE 四条。方案的两条模块开始事件合计为方案输入，两条结束事件合计为输出。链路详情在 A2 下展示两个模块，模块与工作流共用 A2，不能按 attempt_id 单独去重。

[接口契约](interface-monitor-api.md#post-apiv1interface-monitorskill-runtime)约定聚合与分页视角。页面先并发查询摘要、慢任务、模块，再按选定视角加载追踪页。追踪视角按主任务汇总工号与分行，多个值显示数量。展开时带 traceId、agentId 分别按 LIST、PLAN 加载名单和方案，在当前筛选内分别按开始时间升序排列、独立分页。按工号和父调用 ID 标识名单归属，选择方案再带 sapId、batchId 查询对应模块。各查询按事件日期裁剪，详情附加批次过滤。任务监控沿用链路监控的今日、昨日、本周、本月和自定义日期，限最近六个自然月，结束日包含在内，趋势按小时聚合，未落事件的小时不返回。各视角独立读取，数据持续入库时可能短暂不一致。
