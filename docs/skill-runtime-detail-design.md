# 技能运行监控业务明细表与定时计算

实施参考，配合[原始表与增量设计](skill-runtime-incremental-design.md)阅读。适用 ClickHouse 22.3.2.1。保留[现行统计规则](standards/skill-telemetry.md)，入口识别与技能任务时间范围按已确认的新规则单列。下文 SQL 为设计示例，部署使用[正式脚本](../database/clickhouse-runtime-incremental.sql)和[增量 Mapper](../src/main/resources/clickhouse/RuntimeRefreshMapper.xml)。

## 1. 存储、筛选与更新

三表都不单独声明主键。按有效批次 `cityHash64(batch_id)` 分片，目标集群、分片顺序和权重与重建后的原表一致。正常重算由每分片一个执行者写本地复制表，读取走 `_all`。下列路径和集群占位符在部署时与生产核对。

| 表 | 每行代表 | 业务唯一键 | 读取用途 |
|---|---|---|---|
| skill_task_detail | 一次名单或一份报告 | trace_id、agent_id、batch_id | 任务概览、趋势、排行、调用追踪 |
| skill_module_detail | 一次模块执行，重试独立 | 子任务键、attempt_id | 模块汇总、卡片、最慢执行定位 |
| chain_detail | 一条技术链路 | trace_id、batch_id | 链路监控、链路模式的列表及计数 |

### 日期如何保持稳定

建议保留 `anchor_day`，取消每批次单独持久化日期分配清单。用已有的三表旧键回查同时取日期，调度器只保存轮次、版本和检查点。成立条件是同一批次只有一个写入者，故障接管前能确认旧写入已结束且三表旧行完整可见。不能满足条件时停止接管，不能将读不到旧行解释为首次写入。

| 方案 | 跨月补到更早事件时的处理 | 取舍 |
|---|---|---|
| 每轮以最早事件日期分区 | 新日期写有效行、旧日期写失效行 | 两次跨分区写入不能靠同一排序键替换，中断期间可能双计或漏计 |
| 仅业务键排序，按批次哈希分区 | 同键版本直接替换 | 缺少日期前缀，按日查询和按月清理成本需要重新评估 |
| 固定日期，复用已写入的明细 | 只更新原日期下的同键版本 | 保留月分区和按日期裁剪，复用失效处理已有的旧键读取 |

`anchor_day` 是首次成功落入任一明细表时所用的日期。首次计算取当时双源原始事件的最早发生日，按上海时区计算，三表按 batch_id 共享。它只用于存储定位。任务入选用 `workflow_start`，趋势和展示用 `started_at`，链路用 `root_start`。不从 UUID 推断时间，也不用本轮调度日期。

1. 对本轮每批变化日 D，在 D 前后各一天读取三张表的旧键，包括无效行。沿用旧键差集所需的读取，在同一轮内先合并日期再写任一表。每批已有唯一日期则三表共用，完全没有旧行才取双源最小发生日。如已有多个日期，暂停该批并核对，不能直接取最小值掩盖重复。
2. 首次写入前失败且确认没有未完成写入，重跑可重新选日期。已有任一表写入时，即使仅有链路或无效行，也必须复用该日期。三表都完成并确认可见后再提交检查点。重跑分配更高版本。写入超时结果未知时，先确认旧查询终止和写入结果，再重读三表。仅靠租约过期或版本递增无法防止不同日期的双写。
3. 每分片固定一个执行副本，串行同步写入本地三表。补算、历史回填和在线计算遵守同一写入互斥。首期不自动跨副本接管。切换前隔离旧执行者并核实新副本已追平所有已接受写入，无法确认时暂停并回源核验。需要无停顿自动接管时再评估事务性日期登记。
4. 技能任务按 `workflow_start` 匹配 `[S,E)`，取完整批次，不加十分钟。如果保证该开始时间有对应同刻 START 事件，则可用首末入选自然日向两侧各扩一天裁剪 `anchor_day`。仅有 FINISH 携带更早 `started_at` 的历史记录不满足此前提，必须放宽物理范围，无法证明边界时不按锚点裁剪。技术链路仍按原始读取窗口选择候选并验证窗口等价。明细和无效版本需覆盖可查范围及补算边界。超出 24 小时的历史纠错显式指定旧键和存储日期。

**跨月恢复示例**　1 月 1 日的 FINISH 先到，只有技术链路表成功写入，日期为 1 月 1 日。12 月 31 日的 START 随后到达。重跑按 12 月 30 日至 1 月 1 日回查，复用链路表中的 1 月 1 日，三表都写入 1 月分区，业务开始时间修正为 12 月 31 日。若第一轮没有任何写入且确认旧写入已结束，重跑可直接选 12 月 31 日。

## 2. 建表模板

### 2.1 技能子任务

```sql
CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_task_detail
(
    anchor_day Date,
    batch_id String,
    trace_id String,
    agent_id String,
    sap_id Nullable(String),
    bbk_id Nullable(String),
    task_type LowCardinality(String),
    entry_attempt_id Nullable(String),
    parent_attempt_id Nullable(String),
    workflow_start DateTime64(3, 'Asia/Shanghai'),
    started_at DateTime64(3, 'Asia/Shanghai'),
    ended_at Nullable(DateTime64(3, 'Asia/Shanghai')),
    elapsed_ms Nullable(Int64),
    module_total_ms Nullable(UInt64),
    status Nullable(String),
    failure_kind Nullable(String),
    error_code Nullable(String),
    report_hit UInt8,
    module_count UInt64,
    module_hits UInt64,
    input_tokens UInt64,
    output_tokens UInt64,
    token_covered UInt8,
    is_valid UInt8,
    version UInt64
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_skill_task_detail', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id, agent_id);

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_task_detail_all
AS LQ13_DataGovernance.interface_monitor_skill_task_detail
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_skill_task_detail', cityHash64(batch_id));
```

`workflow_start` 用于任务入选，整体 `started_at` 用于展示及趋势。`failure_kind` 保留分类原文以便结果分布按原大小写分组，明细原因可回退到 `error_code`。无终态时耗时为空。Token 值为零与未采集通过 `token_covered` 区分。跨批名单覆盖率必须在工号、专家、时间等筛选后按实际父调用 ID 归并。主任务仍按 trace、专家汇总，工号与机构多值时不任意取一个。

### 2.2 模块执行

```sql
CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_module_detail
(
    anchor_day Date,
    batch_id String,
    trace_id String,
    agent_id String,
    attempt_id String,
    node_id String,
    node_name Nullable(String),
    started_at DateTime64(3, 'Asia/Shanghai'),
    ended_at Nullable(DateTime64(3, 'Asia/Shanghai')),
    elapsed_ms Nullable(Int64),
    status Nullable(String),
    cache_hit UInt8,
    input_tokens UInt64,
    output_tokens UInt64,
    token_covered UInt8,
    is_valid UInt8,
    version UInt64
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_skill_module_detail', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id, agent_id, attempt_id);

CREATE TABLE LQ13_DataGovernance.interface_monitor_skill_module_detail_all
AS LQ13_DataGovernance.interface_monitor_skill_module_detail
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_skill_module_detail', cityHash64(batch_id));
```

先筛选有效子任务，再在同分片按锚点和完整子任务键取模块。模块统计按专家与完整 `node_id` 分组，不能按名称合并。最慢定位同时取同一次执行的 trace、batch、attempt。重试沿用批次并换调用 ID。相同调用 ID 对应多个模块编码必须核查，不能任意选一条。模块明细保留自身起止和耗时，报告的模块时间并集只保存在子任务表。

### 2.3 技术链路

```sql
CREATE TABLE LQ13_DataGovernance.interface_monitor_chain_detail
(
    anchor_day Date,
    batch_id String,
    trace_id String,
    agent_id String,
    root_sap_id String,
    root_bbk_id String,
    root_event_id String,
    root_attempt_id String,
    root_kind LowCardinality(String),
    root_start DateTime64(3, 'Asia/Shanghai'),
    root_end Nullable(DateTime64(3, 'Asia/Shanghai')),
    root_finish_id Nullable(String),
    root_status LowCardinality(String),
    root_error_message Nullable(String),
    elapsed_ms Nullable(Int64),
    chain_type LowCardinality(String),
    data_type LowCardinality(String),
    interface_ids Array(String),
    is_valid UInt8,
    version UInt64
)
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_chain_detail', '{replica}', version)
PARTITION BY toYYYYMM(anchor_day)
ORDER BY (anchor_day, batch_id, trace_id);

CREATE TABLE LQ13_DataGovernance.interface_monitor_chain_detail_all
AS LQ13_DataGovernance.interface_monitor_chain_detail
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_chain_detail', cityHash64(batch_id));
```

技术链路允许空专家并保留 DEBUG。链路监控和链路追踪的链路模式读取 `interface_monitor_chain_detail`，入口归属、终态、链路类型、接口集合沿用 [chains](../src/main/resources/clickhouse/ChainStatisticsMapper.xml)。链路状态与技能结果独立。节点错误文本、工作流 ID 和报文仍从原始事件表筛选，批量耗时在完整链路模式中从批量事件明细计算。按节点错误文本、工作流 ID 或批量耗时筛选时保留[追踪原查询](../src/main/resources/clickhouse/MonitorTraceMapper.xml)，先筛选再计数和分页。当前页的批量调用数、缓存、命中节点及报文等继续按页回源。批量请求模式和批量分钟表不变。

## 3. 一个定时批次如何计算

每轮固定变化键和版本。下面用本地临时输入名表示同一次作业内的中间结果，可用同一 JDBC 会话的临时表或内联子查询实现，不能跨连接假定临时表存在。示例只覆盖变化发现、读取、入口和并集计算、写入和读最新版本的关键 SQL，其他投影沿用 Mapper。中间结果需按内存预算分批，不将整轮事件搬入 Java。

### 3.1 优先验证原表入库时间，变化表为备选

若选择无辅助表路径，在两张 v2 本地原表创建分布式入口之前各增加 `ingested_at DateTime64(3, 'Asia/Shanghai') DEFAULT now64(3, 'Asia/Shanghai')`，同步列定义。先验证时间究竟在分布式入口还是本地写入时生成，确认到目标副本可见的总延迟。这里的 24 小时上限需涵盖实际捕获点。下面示例为 2026-12-30 10:00 至 10:05，实际绑定检查点及重叠窗口。漏捕获仍需轮转对账。若读取开销过大，改用[变化批次表](skill-runtime-incremental-design.md)产生相同的 `changed` 输入，二者不同时建设。

```sql
WITH toDateTime64('2026-12-30 10:00:00', 3, 'Asia/Shanghai') AS lo,
     toDateTime64('2026-12-30 10:05:00', 3, 'Asia/Shanghai') AS hi
SELECT batch_id, min(occurred_date) AS d
FROM
(
    SELECT batch_id, occurred_date FROM LQ13_DataGovernance.interface_monitor_event_v2
    PREWHERE occurred_date BETWEEN toDate(lo - INTERVAL 1 DAY) AND toDate(hi)
    WHERE ingested_at >= lo AND ingested_at < hi AND notEmpty(trimBoth(batch_id))
    UNION ALL
    SELECT batch_id, occurred_date FROM LQ13_DataGovernance.interface_monitor_batch_event_v2
    PREWHERE occurred_date BETWEEN toDate(lo - INTERVAL 1 DAY) AND toDate(hi)
    WHERE ingested_at >= lo AND ingested_at < hi AND notEmpty(trimBoth(batch_id))
)
GROUP BY batch_id;
```

变化发现允许重复通知，不用 FINAL。入库时间不进替换键，内容变化但仍沿用相同事件 ID 的修正不可依赖此路径。重放历史按显式清单补算。将 `changed(batch_id,d)` 展开为 `day_keys`，两原表分别按下列模式读完整历史，显式列裁剪。旧明细也按相同日期批次对读取，改用 `anchor_day`。

```sql
SELECT DISTINCT arrayJoin([subtractDays(d, 1), d, addDays(d, 1)]) AS day, batch_id
FROM changed;

SELECT occurred_date, batch_id, trace_id, agent_id, attempt_id, event_id, occurred_at
FROM LQ13_DataGovernance.interface_monitor_event_v2 FINAL
WHERE (occurred_date, batch_id) IN (SELECT day, batch_id FROM day_keys);
```

### 3.2 同一批输入生成三类明细

普通事件和批量事件分别完成重发去重。按同一批键顺序读取技术链路与技能调用，跨语句不保证快照一致，写入期间的新事件由重叠窗口和对账补算，各自保留不同过滤条件。复用[技能调用配对](../src/main/resources/clickhouse/SkillRuntimeMapper.xml)的阶段、工号、环境、Token 和节点编码规则。`paired_calls` 对应配对后的调用，`entry_flag` 取同次调用非空标识，标识冲突时停止该键发布并核查。先将所有候选入口按下面的顺序选取整行，不能让不同字段来自不同尝试。

```sql
SELECT trace_id, agent_id, batch_id, attempt_id, parent_attempt_id,
       sap_id, bbk_id, typ, result, failure_kind, error_code, cache_state
FROM paired_calls
WHERE typ IN ('LIST', 'PLAN') AND (entry_flag = 1 OR isNull(entry_flag))
ORDER BY trace_id, agent_id, batch_id, ifNull(entry_flag, 0) DESC,
         if(entry_flag = 1, -toUnixTimestamp64Milli(began), toUnixTimestamp64Milli(began)),
         attempt_id
LIMIT 1 BY trace_id, agent_id, batch_id;
```

没有入口候选时用左关联保留任务时间和模块信息，入口与结果保持空值，禁止将服务或模块补作入口。任务类型取有效业务工作流，混合且无确定入口时隔离该键。入口结果决定报告命中，未确定前不计入命中数。先排除缺三键、无 LIST/PLAN 及任一节点 DEBUG 的技能任务。`valid_calls` 已关联选中入口和任务类型，包含非工作流补时信息。未完成节点没有结束时间，不能把默认时间当作终态。

```sql
WITH typ = 'MODULE' AS part,
     part AND isNotNull(began) AND isNotNull(stopped) AND stopped >= began AS valid_interval
SELECT trace_id, agent_id, batch_id,
       minIf(began, typ IN ('LIST', 'PLAN')) AS workflow_start,
       min(began) AS started_at, max(stopped) AS ended_at,
       countIf(part) AS module_count, countIf(part AND cache_state = 'HIT') AS module_hits,
       if(any(task_type) = 'PLAN' AND any(report_hit) = 0 AND countIf(valid_interval) > 0,
          intervalLengthSumIf(toUnixTimestamp64Milli(assumeNotNull(began)),
                              toUnixTimestamp64Milli(assumeNotNull(stopped)), valid_interval),
          NULL) AS module_total_ms
FROM valid_calls
GROUP BY trace_id, agent_id, batch_id;
```

名单取名单工作流 Token，报告仅取模块 Token，覆盖依据是有无采集值。模块按 `typ='MODULE'` 的配对行投影，整份缓存命中排除模块。链路从双源事件按 `trace_id,batch_id` 计算，沿用 `chains` 中的 `argMinIf` 入口、`argMaxIf` 终态、成功失败组合及 `MIXED` 判定，不应用技能三键和 DEBUG 排除。时间差统一用毫秒时间戳相减。技术链路分位数沿用 exact，任务分位数沿用 TDigest，均按筛选后的样本计算。

### 3.3 版本更新和失效

本轮按表生成与目标业务列对应的 `next_*` 快照，包含固定锚点。每张表取目标批次旧有效键与新键的差集，旧键消失时复制旧行并把 `is_valid` 置零。不能只写仍然存在的行。例如迟到 DEBUG 使任务和模块失效，但技术链路仍写有效 DEBUG 版本。以下展示模块的完整写入形式，`old_modules` 必须已经限定为本轮完整回查成功的批次，且先取最新整行。示例版本 105 由调度器绑定替换。实际投影顺序与 DDL 固定，发布前校验一键一行。

```sql
INSERT INTO LQ13_DataGovernance.interface_monitor_skill_module_detail
SELECT n.*, toUInt8(1), toUInt64(105) FROM next_modules AS n
UNION ALL
SELECT o.anchor_day, o.batch_id, o.trace_id, o.agent_id, o.attempt_id,
       o.node_id, o.node_name, o.started_at, o.ended_at, o.elapsed_ms,
       o.status, o.cache_hit, o.input_tokens, o.output_tokens, o.token_covered,
       toUInt8(0), toUInt64(105)
FROM old_modules AS o
WHERE o.is_valid = 1 AND (o.anchor_day, o.batch_id, o.trace_id, o.agent_id, o.attempt_id)
    NOT IN (SELECT anchor_day, batch_id, trace_id, agent_id, attempt_id FROM next_modules);
```

读路径示例查询上海时间 12 月 30 日开始的报告。假定已核实有对应同刻 START，锚点范围为 12 月 29 日至 31 日。按稳定日期键裁剪，取最新行后再筛选业务时间、归属、状态及有效性。

```sql
SELECT trace_id, agent_id, count() AS reports,
       if(count(module_total_ms) > 0,
          quantileTDigest(0.95)(module_total_ms), NULL) AS module_p95_ms
FROM
(
    SELECT trace_id,agent_id,module_total_ms,is_valid,task_type,workflow_start
    FROM LQ13_DataGovernance.interface_monitor_skill_task_detail_all FINAL
    WHERE anchor_day BETWEEN toDate('2026-12-29') AND toDate('2026-12-31')
)
WHERE is_valid = 1 AND task_type = 'PLAN'
  AND workflow_start >= toDateTime64('2026-12-30 00:00:00', 3, 'Asia/Shanghai')
  AND workflow_start < toDateTime64('2026-12-31 00:00:00', 3, 'Asia/Shanghai')
GROUP BY trace_id, agent_id
SETTINGS optimize_move_to_prewhere = 0;
```

## 4. 上线验证条件

设计示例已在 ClickHouse 22.3.2.1 解析。实施脚本与 MyBatis 查询另在单分片隔离库执行，见[本机验证记录](skill-runtime-incremental-design.md#本机验证记录)。复制、跨分片归并和生产性能仍需验证。

- 用跨月迟到、入口重试、旧入口改选、重复事件、迟到 DEBUG、模块消失和相同批次多专家核对三表最新键。中断在任一表写入后重跑，检查同一业务键跨分区的有效行数始终不超过一条。变化行经副本确认可见后才推进检查点。
- 技能回源先按完整键找候选，再读取双源完整批次，重新确认最早工作流开始时间后筛选。禁止沿用原窗口截断逻辑。未结束时展示当前已知结果，无有效终态的耗时为空，不能用查询结束时间补齐。异步终态可以延长耗时，入口决定最终业务结果。迟到 DEBUG 可使整个任务失效，迟到的更早工作流也可能改变任务归属日期。
- 验收时固定数据版本，对 10:00 开始、10:05 入口成功、10:30 异步结束的任务，分别查询 10:00–10:10 和 10:00–11:00，两次均应得到 30 分钟。增加同主任务下 10:10 开始的另一报告，短窗口只保留第一份。若第一份另有 09:59 开始的有效关联服务，整体耗时应为 31 分钟。
- 技术链路的独立窗口仍可能截断节点，未证明等价时保留链路原查询。技能明细和技能回源同步启用新入口规则。
- 分别记录发现增量、三日回查、读旧版本、三表写入、在线 FINAL 和后台合并的成本。若每日随机批次触达大量索引粒度，比较按日批量重算与分散回查，不以命中行数估算物理读取量。按[增量方案的上线条件](skill-runtime-incremental-design.md)决定是否切换。
