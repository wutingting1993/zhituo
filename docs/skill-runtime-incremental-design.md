# 技能运行监控增量计算设计与实施

[实施与恢复](#实施与恢复)列出部署顺序、查询切换及异常处理。方案适用 ClickHouse 22.3.2.1，保留现有采集链路，不增加 Flink 作业。生产 DDL、写入方式、负载和保留期尚未核实。本稿不改变[现行埋点规范](standards/skill-telemetry.md)或[接口契约](interface-monitor-api.md)。

## 生产样本与项目建表脚本核对

用户提供的 `system.parts` 活动 Part 汇总仅有 `202612`。按上次提供的本地查询口径，以下是查询节点的物理数据，不代表所有分片、去重后的业务量或完整月份。磁盘值经格式化，单位成本取近似值。

| 本地表 | 行数 | 活动 Part | 占用 | 每行磁盘字节 |
|---|---:|---:|---:|---:|
| interface_monitor_event | 22,473,669 | 18 | 2.77 GiB | 132.3 |
| interface_monitor_batch_event | 4,728,107 | 10 | 283.17 MiB | 62.8 |
| 合计 | 27,201,776 | 28 | 3.047 GiB | 120.3 |

按普通事件当前单位成本，若同一统计范围每天新增一千万行，30 天约 36.98 GiB，未含批量表、副本和合并临时空间。新增变化表及明细表需实测自身压缩率。活动 Part 数不能推算分片数或写入批次。

| 脚本来源 | 分区键 | 排序键或分片表达式 |
|---|---|---|
| 报表本地示例，两张事件表 | occurred_date | (occurred_date, event_id)，本地分布式用 rand() |
| api-config/sql/clickhouse/interface_monitor_schema.sql 普通事件 | occurred_date | (occurred_at, interface_id, event_id) |
| api-config/sql/clickhouse/interface_monitor_batch_lifecycle_schema.sql 批量事件 | occurred_date | (occurred_date, event_id) |
| api-config/sql/clickhouse/interface_monitor_request_trace.sql 两张分布式表 | 沿用本地表 | cityHash64(batch_id) |

本机实查 ClickHouse 22.3.2.1 的 `system.tables` 和 `system.clusters`，两张事件本地表均为 `ReplacingMergeTree`，日分区、排序键 `(occurred_date, event_id)`。两个 `_all` 表均使用 `Distributed(..., rand())`，`local_monitor` 只有一个分片、一个副本，无法验证跨分片归并。

重建前生产按用户确认的 `ReplicatedReplacingMergeTree` 本地表和 `Distributed(..., rand())` 分布式表设计。`api-config` 的 `cityHash64(batch_id)` 仅为脚本配置，不作为部署依据。现场分区值呈年月格式，具体分区表达式、排序键和分片数仍待核实。

多分片下，同一批次的不同写入批次可能落到不同分片。每轮从每个分片选一个可用副本，全局合并变化键，把同一份受影响键集发到所有分片查回历史，再跨分片按来源和事件 ID 去重、配对和计算。不能只查本轮有新事件的分片。结果表新旧版本需要稳定路由，不沿用随机写入。性能评估须计入键集分发、跨分片返回及归并开销。验证时将同一任务的 START、FINISH、重发和重叠模块分置不同分片，核对单分片迟到能否修正整份报告。

以下查询仅取元数据。分布式表引擎定义需在现场核对，分享时隐藏连接信息。集群拓扑按实际使用的集群名解读。

```sql
SELECT name, engine, partition_key, sorting_key, primary_key
FROM system.tables
WHERE database = 'LQ13_DataGovernance'
  AND name IN ('interface_monitor_event', 'interface_monitor_batch_event',
               'interface_monitor_event_all', 'interface_monitor_batch_event_all');

SELECT cluster, shard_num, count() AS replicas
FROM system.clusters
GROUP BY cluster, shard_num
ORDER BY cluster, shard_num;
```

## 生产分片模拟与重建建议

以下为用户在生产分布式表上按 `cityHash64(batch_id) % 3 + 1` 模拟的三个等权目标分片，不能据此推断现网分片数量。使用同一次联合查询的计数，与上文单节点物理行数分开看。

| 目标分片 | 普通事件 | 批量事件 | 合计 | 合计相对均值偏差 |
|---|---:|---:|---:|---:|
| 1 | 88,526,022 | 18,921,792 | 107,447,814 | −1.247% |
| 2 | 88,362,835 | 18,916,413 | 107,279,248 | −1.402% |
| 3 | 92,784,319 | 18,902,124 | 111,686,443 | +2.649% |

独立查询中 269,674,836 条普通事件有 4,401,948 条按 trimBoth 判空（1.632%），全零 UUID 为 0。本机 22.3.2.1 验证空串映射到第 3 组。若全部判空记录均为原始空串，按联合查询估算扣除后普通事件最大偏差约 0.116%，合计约 0.103%。查询时点不同且纯空格可能映射到其他组，以上仅为估计。非空批次约 2,301 万，P99 约 58、P99.9 约 720、最大 35,166 条，需验证高峰小时和计算负载。

建议新建两张事件表的分布式入口统一按有效 batch_id 路由，重建迁移期间缺失批次的旧事件以稳定 event_id 作为分片回退键，保留原值，不生成虚假业务批次。两路埋点在批次创建时生成一次 UUID，重试、异步与下游透传，不能逐事件补号。先区分缺失来源与确实没有业务批次的技术事件。技能统计仍要求三键完整。

现有随机路由阶段继续全分片归并。新表在权重、分片顺序、写入路径及历史迁移一致性核验通过后，改用同批分片内计算，跨批汇总仍全局归并。不再规划独立的周期性重新分片任务。优先验证原表入库时间方案，变化批次表为备选。

## 1. 重建两张原始表

推荐保留按发生月归档，两张原始本地表仅声明 `ORDER BY`，默认主键与完整排序键一致，依次为发生日、批次、调用和事件。重建后仅保存一份原始事件，配套[三张业务明细表及计算模板](skill-runtime-detail-design.md)。下列原表 DDL 展示两种增量发现方案共用的结构。优先方案需在建立分布式入口前按明细模板为两张本地表补充 `ingested_at`。以下是用于评审的结构模板，替换集群名和复制路径后仍需在隔离环境验证。模板从本节点现有表继承业务列，实际发布前用生产 DDL 展开、比对所有列、默认值、编解码、TTL、索引、权限和依赖视图，不能假定 `AS` 会继承全部表级配置。各分片使用独立复制路径，同分片副本共享路径。

```sql
CREATE TABLE LQ13_DataGovernance.interface_monitor_event_v2
AS LQ13_DataGovernance.interface_monitor_event
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_event_v2', '{replica}')
PARTITION BY toYYYYMM(occurred_date)
ORDER BY (occurred_date, batch_id, ifNull(attempt_id, ''), event_id);

ALTER TABLE LQ13_DataGovernance.interface_monitor_event_v2
    ADD COLUMN is_entry Nullable(UInt8) DEFAULT NULL;

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_event_v2
AS LQ13_DataGovernance.interface_monitor_batch_event
ENGINE = ReplicatedReplacingMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_batch_event_v2', '{replica}')
PARTITION BY toYYYYMM(occurred_date)
ORDER BY (occurred_date, batch_id, ifNull(attempt_id, ''), event_id);

CREATE TABLE LQ13_DataGovernance.interface_monitor_event_v2_all
AS LQ13_DataGovernance.interface_monitor_event_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_event_v2',
    cityHash64(if(empty(trimBoth(batch_id)), event_id, batch_id)));

CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_event_v2_all
AS LQ13_DataGovernance.interface_monitor_batch_event_v2
ENGINE = Distributed('__MONITOR_CLUSTER__', 'LQ13_DataGovernance', 'interface_monitor_batch_event_v2',
    cityHash64(if(empty(trimBoth(batch_id)), event_id, batch_id)));
```

- 保留 `batch_id String`，历史空值和非标准编码不做强制 UUID 转换。合法值按原文哈希，空白仅用于判断回退。新批次生成一次 UUID，全程同一字符串。两路必须走同一拓扑的分布式入口，确认复制分片写入策略和历史回填路由。副本数不等于分片数。
- `is_entry` 只加在含工作流的普通事件表，1 为入口，0 为非入口，NULL 为历史未提供。批量 HTTP 不参与技能入口判定。Flink 显式列映射，历史记录留 NULL。普通事件与批量事件保留发生日期及毫秒时间，确保上海日期和原始日期一致。
- 发生月便于按月管理，日期前缀适配现有 Mapper 的日期过滤。同一天内同一批次相邻，事件 ID 区分 START、FINISH 并支持重发去重。两表都保留可空的 `attempt_id`，键表达式用 `ifNull(attempt_id, '')` 兼容历史空值。重发必须保持日期、批次、归一化调用 ID 和事件 ID 不变。迁移前核查同一来源的事件 ID 是否对应多个键，尤其是首次缺失调用 ID、重发时补值的情况。事件顺序仍按阶段和时间判断。无版本原表仅用于内容一致的重发，业务纠错需单独处理旧键。不要把入库时间放入替换键。
- 代价是小时查询可能读取全天候选数据，单独传 batchId 也不能保证裁剪日期。对比重建前后 的小时链路查询、批次回查和全日统计，若小时查询退化超出预算则不切换。保留现有原表直查路径。

## 2. 增量发现的备选方案

正常迟到不超过 24 小时，优先用两张原表的入库时间及发生日期裁剪发现增量。若反复读取时间列超出预算，改用下面的窄表和本地视图捕获变化，不重复建设两条路径。

```sql
CREATE TABLE LQ13_DataGovernance.interface_monitor_batch_changes
(
    captured_at DateTime64(3, 'Asia/Shanghai'),
    occurred_date Date,
    batch_id String
)
ENGINE = ReplicatedMergeTree('/clickhouse/tables/{shard}/LQ13_DataGovernance/interface_monitor_batch_changes', '{replica}')
PARTITION BY toDate(captured_at)
ORDER BY (captured_at, batch_id, occurred_date);

CREATE MATERIALIZED VIEW LQ13_DataGovernance.mv_event_batch_changes
TO LQ13_DataGovernance.interface_monitor_batch_changes AS
SELECT now64(3, 'Asia/Shanghai') AS captured_at, occurred_date, batch_id
FROM LQ13_DataGovernance.interface_monitor_event_v2
WHERE notEmpty(trimBoth(batch_id))
GROUP BY occurred_date, batch_id;

CREATE MATERIALIZED VIEW LQ13_DataGovernance.mv_http_batch_changes
TO LQ13_DataGovernance.interface_monitor_batch_changes AS
SELECT now64(3, 'Asia/Shanghai') AS captured_at, occurred_date, batch_id
FROM LQ13_DataGovernance.interface_monitor_batch_event_v2
WHERE notEmpty(trimBoth(batch_id))
GROUP BY occurred_date, batch_id;
```

两个视图只对当前写入块内的日期和批次去重。不同块和两路来源可以重复通知，每轮再去重。每条通知都同时回查两张原表，按 trace 和专家拆开，不能仅凭 batchId 合并任务。只存三列不能按事件 ID 对账，恢复时按批次核对业务结果。视图挂在实际接收 INSERT 的本地表，避免在分布式表和本地表重复挂载。验证原表写入失败重试、目标写入失败、复制延迟及复制副本切换。捕获时间代表处理时刻，不是提交位点。先不写死 TTL，保留期至少覆盖允许的最长停机、追赶和核对周期。

```sql
SELECT batch_id, groupUniqArray(occurred_date) AS changed_days
FROM LQ13_DataGovernance.interface_monitor_batch_changes
WHERE captured_at >= toDateTime64('2026-12-30 10:00:00', 3, 'Asia/Shanghai')
  AND captured_at <  toDateTime64('2026-12-30 10:05:00', 3, 'Asia/Shanghai')
GROUP BY batch_id;
```

## 3. 完整回查和性能边界

已确认正常入库迟到不超过一天，按 24 小时设计。若捕获窗口为 [L, R)，正常新事件的发生时间在 [L − 24 小时, R) 内，按上海日期取覆盖的自然日。适用于新增事件发现和近期对账，调度追赶按原检查点窗口计算。此限制不约束同一批次首尾事件的间隔，也不适用于主动历史回填。

已确认同一 batchId 在两张原表中的最早与最晚事件发生时间相差不超过 24 小时。以每批本轮任一变化事件的上海发生日 D 为锚点，回查 D−1、D、D+1 三个自然日，包含首尾日期。按发生日范围过滤，不能以捕获日代替 D。例如 1 月 1 日发生、1 月 2 日入库的终态，回查 12 月 31 日至 1 月 2 日，可覆盖上月的 START。

1. 同批同分片核验通过后，每分片选一个进度达标的副本，对每批取 `min(occurred_date)` 作为 D。旧随机路由仍按前文全局路径。
2. 将每个批次展开为三个 `(occurred_date, batch_id)` 对，去重后按日期合并批次集合，两张原表分别按 `occurred_date = #{day} AND batch_id IN (...)` 批量读取。不可只查捕获日或全局最近两天。对完整事件去重、配对、按业务键计算，主任务和跨批名单关联在明细层按实际调用 ID 归并。
3. 正常补算无需批次日期索引和全历史回查。发现跨度超过 24 小时或历史回填无法保证该约束时，单独按完整批次回源核对。若原始数据不全，保留旧结果并报告缺口。
4. 每五分钟数千个随机批次可能触及大部分读取粒度。对比全历史、可证明日期范围和原查询的实际 `read_rows`、`read_bytes`、CPU、峰值内存以及每小时总开销。若新流程持续反复读取大部分历史，禁止切换该重算路径，原查询继续服务。没有实测前不承诺仅扫描增量行。

## 4. 调度及恢复

1. 报表后端只允许一个有效执行方。现有[刷新说明](interface-monitor-api.md)仅保证实例内串行。多实例使用 MySQL 条件更新获取分片写入权并递增运行号，提交进度时校验占用和运行号。写入结果不明时不自动接管。每次重新执行分配更高版本，禁止旧执行者推进检查点。首期每分片固定执行副本，接管前隔离旧写入并确认三表可见性，按[固定日期恢复规则](skill-runtime-detail-design.md)复用已写明细中的日期，不另建批次日期清单。
2. 初始试算周期五分钟、安全延迟一分钟、重叠两分钟。每轮从上次成功上界回退两分钟，右端取当前时间减安全延迟与上次上界加五分钟的较小值。停机后逐段追赶，不跳到当前时刻。初次启动由初始化切点设定检查点。
3. 所有分片可用后读取变化键，按完整对象重算。源分片缺失、历史不完整或同 ID 内容冲突时停止该批发布。若重试期间有新增事件，按新版本重新读取和计算。计算不依赖暂存的部分结果。
4. 三张明细按稳定业务键路由到固定分片，采用带版本的复制替换表。相同对象的分区和排序键不得随入口、开始时间或状态改变。先取最新整行再过滤状态、时间、有效性，失效键写无效版本。三表写入并确认可见后才提交检查点。中间失败整批重跑，允许短暂跨表不一致。若业务要求原子可见，需另行设计发布机制。
5. 长 INSERT、时钟偏差、复制延迟和视图异常可能越过重叠窗口。每日低峰从两张原表按发生日轮转枚举有效批次，与已有明细键取并集后重算核对，覆盖已有键缺少部分节点及失效记录。近期优先，完整轮转周期必须短于原始数据保留期。原表删除、分区替换和批次纠错需显式提交旧键和新键。长停机越过变化表保留期时先修复缺口再恢复进度。
6. 原始事件过期导致无法完整重算时保留旧结果并报告缺口，不用部分事件覆盖。没有可靠入库位点时不能承诺任意迟到都在下一轮修复。

## 5. 业务结果及查询切换

| 目标 | 唯一键 | 读者 |
|---|---|---|
| 技能子任务 | traceId + agentId + batchId | 任务概览、分布、趋势、排行、调用追踪及报告卡片 |
| 模块执行 | 子任务键 + attemptId | 模块统计和执行卡片 |
| 技术链路 | traceId + batchId | 链路监控及链路追踪的链路列表 |

批量监控继续用分钟表。链路节点、报文、异常诊断继续查事件和 Payload。明细未追上时，实时诊断必须能直接凭原始标识定位。

- 新数据优先明确标记的入口，多个明确入口重试取开始最晚的一次。无明确入口且全部明确为非入口时暂空。历史候选仅取未提供标记的有效 LIST、PLAN 工作流中开始最早者，同时间按 attemptId 升序。先按调用配对，再选择入口，避免 FINISH 缺字段覆盖 START 的标记。仅保存入口和父调用 ID，无额外入口管理字段。
- 整体耗时与业务入口独立。保留最早 LIST/PLAN 开始时间用于筛选，另存整体起止。每份非整单命中报告取有效模块区间并集，零值有效，无样本为空。按筛选范围对报告样本计算 P90/P95。迟到 DEBUG 使整个技能子任务及所属模块失效，技术链路独立处理。
- 任务监控按最早有效 LIST/PLAN 开始时间筛选，完整计算入选子任务，取消技能统计的结束加十分钟截断。回源也按完整批次计算。技术链路明细使用完整批次，默认批量监控保持独立规则。

## 6. 验证与上线顺序

1. 只读核实生产两类事件的实际建表语句、分片副本、写入批次、迟到分布、保留期和业务可接受延迟。采集现有查询与入库延迟基线。
2. 在隔离环境按生产实际分片与时间分布回放，比较原查询、原表入库时间和变化键表方案的成本。分别记录各分片读取行数与字节、选中粒度、CPU、内存、写入 P95、活跃 Part、合并积压、网络、每轮耗时和检查点滞后。统计全天后台任务与实际访问量下前台查询的总成本，避免把协调节点与分片指标重复相加。
3. 初始建议要求正常五分钟轮次 P95 低于三分钟，高峰后积压可回落，写入 P95 和在线查询 P95 服从生产服务目标，后台合并无持续积压。阈值待实测和业务确认。若旧查询访问稀少、全日总成本反增，保留按需查询。
4. 并行建立新表，保留旧表和旧读写路径。记录可重放的采集位点，确保旧表持续写入，按显式列回填历史到两个新分布式入口，再从切点重放增量（备选方案先挂载变化视图）。回填批次单独生成初始明细，不能依赖视图补历史。无重放能力时先建立受控双写或安排停写窗口。回填与增量复用去重、重算和版本分配。完成全量对账后影子比对 1、7、30 天数据，覆盖入口变化、重试、迟到、跨天、缓存、DEBUG 和时间边界。入口规则变化和完整批次取数产生的差异分别核对，其余按现行口径核对。
5. 按查询逐项切换，回退期保持旧表同步，异常时恢复原 Mapper 及旧写入路径并暂停新计算，保留原始事件。未验证前不改生产表或切流。

## 核对依据

设计示例已在 ClickHouse 22.3.2.1 解析。实施脚本的单分片验证见[本机验证记录](#本机验证记录)。复制配置、生产权限、多分片一致性和备选物化视图均未验证。

- [任务查询](../src/main/resources/clickhouse/SkillRuntimeMapper.xml)、[技术链路查询](../src/main/resources/clickhouse/ChainStatisticsMapper.xml)、[追踪查询](../src/main/resources/clickhouse/MonitorTraceMapper.xml)、[批量统计](../src/main/resources/clickhouse/MonitorStatisticsMapper.xml)
- ClickHouse 官方文档 [稀疏主索引](https://clickhouse.com/docs/guides/clickhouse/data-modelling/sparse-primary-indexes)和[物化视图写入语义](https://clickhouse.com/docs/reference/statements/create/view)。仅引用通用机制，生产启用前按 22.3.2.1 验证。

## 实施与恢复

本分支默认 `RUNTIME_SOURCE=legacy`、`RUNTIME_REFRESH_ENABLED=false`。发布代码不会建表、启动增量或切换查询。三种来源使用相同的任务监控接口，参数、响应和错误码见[接口文档](interface-monitor-api.md)。

| RUNTIME_SOURCE | 用途 | 依赖 |
|---|---|---|
| `legacy` | 旧查询、回退 | 原表继续接收事件，沿用旧入口与时间窗口 |
| `raw` | 核验完整结果 | v2 双源，按开始时间找候选完整键，再回读全部关联事件。历史 FINISH 的开始时间可能早于发生日期，未按锚点截断。存在大范围扫描和广播集合的成本，仅用于受控比对 |
| `detail` | 任务监控全部视图 | v2 明细已追平并核对。模块与筛选内报告使用同分片关联，主任务和名单覆盖率跨批次归并 |

链路明细已参与重算。链路监控和链路追踪的链路模式已切换到完整链路明细。链路节点、报文、异常原文和调用树仍从原始事件表按完整 `traceId + batchId` 下钻。默认批量模式和独立批量监控继续保留自己的入口窗口。只切换任务监控时保持旧表采集。不要单停旧写入。

### 准备和历史回填

1. 对照各节点 `SHOW CREATE TABLE`、`system.clusters` 和实际写入列，核实引擎、复制路径、时区、分片顺序与权重。按节点执行[并行建表脚本](../database/clickhouse-runtime-incremental.sql)，将 `__MONITOR_CLUSTER__` 换成实际集群名。复制表按分片共享路径、每副本独立名称。本机单副本没有 Keeper 时可用以下命令生成本地版本，检查输出后再执行。所有脚本均保留旧表。

```sh
sed -E "s/__MONITOR_CLUSTER__/local_monitor/g; s/ReplicatedReplacingMergeTree\\('[^']+', '[^']+', version\\)/ReplacingMergeTree(version)/g; s/ReplicatedReplacingMergeTree\\('[^']+', '[^']+'\\)/ReplacingMergeTree()/g" database/clickhouse-runtime-incremental.sql > /private/tmp/runtime-local.sql
```

2. 固定采集位点，确保可重放或受控双写。两路 v2 写入分别走对应的 `_v2_all`。[工作流投影](../database/flink-skill-runtime.sql)增加 `is_entry`，只映射到新事件表，旧输出保持旧列。批量事件无此列。`ingested_at` 在线写入不传值，验证其生成点和副本可见性。物化的 `occurred_date` 不传值，普通日期列按上海时区从该阶段的 `occurred_at` 计算。确认新数据批次非空、开始和结束使用相同标识，重发不改变排序键。
3. 按生产实际列对齐[历史回填脚本](../database/clickhouse-runtime-backfill.sql)。替换 `__FROM__` 和 `__UNTIL__`，按左闭右开切小段执行，核对每段唯一事件键数及抽样字段。历史行 `ingested_at` 显式使用发生时间，`is_entry` 为空。历史与实时位点不能遗漏或以旧行覆盖带入口标记的新行。空批次保留在原始层。核实双源复制、分布式队列和去重后从位点重放。
4. 在报表业务库执行[检查点建表](../database/mysql-runtime-refresh.sql)。按脚本注释为每分片插入一行，首次全量计算将 `through_time` 设为历史回填最早发生时刻，精度毫秒，上海时间。初始明细复用同一调度器按历史 `ingested_at` 逐段追赶。已有明细禁止重置版本。回填段早于已完成检查点时，先停调度、确认没有在途写入，保留版本并把 `through_time` 回退到该段左界，再恢复追赶。

### 调度和故障恢复

- 每个分片只给一个报表进程配置 `RUNTIME_REFRESH_ENABLED=true`、独立的 `RUNTIME_SHARD` 和直连该分片指定副本的 `CLICKHOUSE_JDBC_URL`。同一分片共用业务库和分片标识，禁用随机负载均衡。查询实例可只配置读来源。
- [调度器](../src/main/java/com/cmbchina/infrastructure/monitor/supportimpl/RuntimeRefreshJob.java)每次执行结束五分钟后再运行，单次最多处理十二个五分钟窗口。右端不超过当前时间减一分钟，左端回退两分钟。变化发现每页至多 10000 个批次编号，每 500 个编号读双源及旧锚点并重算。为合并变化日，读取从左端自然日减两天到右端自然日加一天，覆盖所有 D±1。原始事件不进入 Java 内存。
- 本地同步写任务、模块、链路，再对每张表 `FINAL` 后仍为旧版本的有效键写失效行。核对有效版本及每份方案的模块数后才推进检查点。变化发现查询失败或数量不符时保留旧进度，下轮领取更高版本重算。三表之间为最终一致。核对 `through_time` 的滞后和 `running` 状态，检查复制和分布式队列，定期按发生时间分段核对两源与明细。可见延迟超出重叠与安全窗口时需回退检查点补算。
- 写入异常、进程中断、锚点冲突等会保留 `running=1`。先停旧执行者，核对 `system.processes`、复制队列和三张表最新版本，排除在途写入、数据缺口和锚点冲突。确认同副本可见或接管副本已追平后，在业务库按 `shard_id`、原 `version` 和 `running=1` 条件将 `running` 改为 0，确认仅更新一行。保留版本和原进度，重启后领取更高版本。禁止直接删检查点或用超时强制抢占。
- 切换前先比对原始键数、同键跨分片情况、`raw` 与 `detail` 的结果和资源消耗。只有核验过历史边界、重发、重试、迟到 DEBUG、跨月、异常恢复及代表性数据性能后再启用 `detail`。回退时切回 `legacy`，暂停计算前先等当前轮结束，保留新表和检查点。

## 本机验证记录

2026 年 12 月 30 日，在本机独立的 `zhituo_runtime_qa_1230` 库验证。ClickHouse 22.3.2.1 使用一分片一副本，按本地部署说明将复制引擎替换为 `ReplacingMergeTree`，保留 `Distributed` 入口。MySQL 8.0.46 保存分片检查点。临时验证程序将 Mapper 库名替换为隔离库名，经 JDBC、MyBatis 直接调用 `RuntimeRefreshJob.run()` 和 `SkillRuntimeMapper.query()`，未启用常驻调度或切换在线服务。

| 验证场景 | 实测结果 |
|---|---|
| 首轮写入 | 44 条普通事件中有两条重发，去重后 42 条，另有两条批量 HTTP 事件。五张本地表的实际主键均与排序键一致 |
| 时间范围 | 查询 `[11月30日 23:55, 12月1日 00:10)`，报告工作流 00:00 开始，关联服务 23:59 开始，批量 HTTP 00:30 结束，报告计时 1,860,000 毫秒。00:10 开始的另一报告未入选，扩大窗口后入选 |
| 模块并集 | 相对开始秒数为 `[2,12]`、`[6,16]`、`[8,11]`、`[20,25]`、`[30,30]`，结果 19,000 毫秒，五次调用的输入及输出 Token 分别为 5、10。独立零时长样本为 0，整份缓存命中无样本 |
| 入口与终态 | 明确入口重试取较晚开始的成功调用，后结束的内部失败未覆盖结果。仅有非入口时入口为空，补到入口后更新。无终态任务耗时为空 |
| 跨月迟到 | 12 月 1 日先到 FINISH，随后补 11 月 30 日 START 和更早的历史入口。锚点仍为 12 月 1 日，入口改为更早调用，状态由成功变失败，耗时从 15 秒更新至 125 秒 |
| 迟到 DEBUG | 目标专家的任务及模块均失效，同 trace、同批次另一专家保留，技术链路标为 DEBUG |
| 中断和恢复 | 501 个模拟批次，第 25 版写完首组 500 行任务后主动中断。再次执行仍停在 02:00，未抢占。核实没有在途写入后按版本解除占用，第 26 版重算得到 501 个唯一任务和 501 条唯一链路，均无双计 |
| 旧表迁移 | 隔离库两张旧表按 `rand()` 分片，各一条事件，连续回填两次，四张新旧表各有一个唯一事件键。历史入口识别成功，双源整体耗时 120 秒。另经分布式表省略新列写入，入口标志为空，入库时间和同语句 `now64` 秒差为 0 |

六类查询在首次计算、迟到补算、组合筛选和扩大窗口后，`raw` 与 `detail` 返回记录排序后逐字段相同。组合筛选包括机构、客户经理、PLAN 和 SUCCESS。`legacy` 六类查询均可执行。以下为短窗口一次预热后五轮 JDBC 调用的耗时中位数，单位为毫秒。每轮先查 `raw`，再查 `detail`，包含连接及映射成本。`raw` 使用 v2 完整回源，不代表旧线上查询。

| 视图 | raw | detail |
|---|---:|---:|
| SUMMARY | 94 | 17 |
| MAIN | 91 | 17 |
| ROUND | 89 | 14 |
| DETAIL | 94 | 24 |
| MODULE | 91 | 22 |
| SLOW | 141 | 24 |

样本只验证功能和本机查询路径。尚需验证真实采集延迟、定时触发、跨副本接管、三分片汇总、每日千万级事件下的扫描与合并成本。上述耗时不能用于生产容量估算。
