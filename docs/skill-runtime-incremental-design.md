# 监控增量计算与部署

ClickHouse 22.3.2.1。运行时只读写以 `_v2` 结尾的监控表。所有页面共用一次同步刷新，无应用定时任务。旧表只在[一次性迁移](../database/clickhouse-runtime-backfill.sql)中作为输入。

## 数据流

| 功能 | 本地表（省略 interface_monitor_） | 查询依据 |
|---|---|---|
| 总览、接口、专家、排行、趋势 | execution_detail_v2 → offline_daily_v2 | 接口执行和实际尝试按发生日及阶段去重，按十分钟桶合并 |
| 任务监控、调用追踪 | skill_task_detail_v2、skill_module_detail_v2 | 先归并完整子任务，按工作流开始时间筛选 |
| 链路监控、链路追踪 | chain_detail_v2 | 按 traceId + batchId 取完整链路及最终结果 |
| 默认批量追踪、批量调用耗时 | batch_call_detail_v2 | 从调用阶段还原入口及耗时，保留独立入口窗口 |
| 批量监控、专家批量指标 | batch_call_detail_v2 → batch_minute_v2 | 仅接口引擎 HTTP 批量入口，按分钟汇总 |
| 节点、异常文本、缓存证据、报文 | event_v2、batch_event_v2、payload_v2 | 按业务键读取原始证据，报文无需刷新 |

分布式表把 `_all` 放在版本前，如 `interface_monitor_chain_detail_all_v2`。在线统计只合并当前所有分片均已覆盖的时间桶。每片指标先按版本去重，再累计次数、合并秒级计数与分位数状态，覆盖时长只计一次。明细和指标分表写入，跨表没有事务快照，刷新期间可能短暂不同步。

## 生产分片模拟与重建建议

以下为用户在生产分布式表上按 `cityHash64(batch_id) % 3 + 1` 模拟的三个等权目标分片，不能据此推断现网分片数量。使用同一次联合查询的计数，与上文单节点物理行数分开看。

| 目标分片 | 普通事件 | 批量事件 | 合计 | 合计相对均值偏差 |
|---|---:|---:|---:|---:|
| 1 | 88,526,022 | 18,921,792 | 107,447,814 | −1.247% |
| 2 | 88,362,835 | 18,916,413 | 107,279,248 | −1.402% |
| 3 | 92,784,319 | 18,902,124 | 111,686,443 | +2.649% |

独立查询中 269,674,836 条普通事件有 4,401,948 条按 trimBoth 判空（1.632%），全零 UUID 为 0。本机 22.3.2.1 验证空串映射到第 3 组。若全部判空记录均为原始空串，按联合查询估算扣除后普通事件最大偏差约 0.116%，合计约 0.103%。查询时点不同且纯空格可能映射到其他组，以上仅为估计。非空批次约 2,301 万，P99 约 58、P99.9 约 720、最大 35,166 条，需验证高峰小时和计算负载。

## 实施与恢复

1. 核对拓扑、权重、复制路径和写入账号。按节点运行[完整建表脚本](../database/clickhouse-runtime-incremental.sql)，替换 `__MONITOR_CLUSTER__`。报表库执行[检查点脚本](../database/mysql-runtime-refresh.sql)。两张原始事件表按月分区，排序键和隐式主键均为发生日、批次、调用、事件。重发必须保持键和内容不变。
2. 记录采集位点。普通事件、批量事件、正文分别写 `interface_monitor_event_all_v2`、`interface_monitor_batch_event_all_v2`、`interface_monitor_payload_all_v2`。工作流使用[采集投影](../database/flink-skill-runtime.sql)，按名称映射，省略物化日期和自动生成的入库时间。新事件必须传相同的非空批次 UUID。历史无批次的事件不造批次，只参与适用的接口统计。按发生日回填并核对键数，确认副本可见后从位点恢复采集。
3. 配置 `CLICKHOUSE_CLUSTER`、`CLICKHOUSE_JDBC_URL` 和数据库账号。应用从 `system.clusters` 自动发现分片，串行直连每片第一副本，核实目标后写本地表。分片一以集群名为标识，其他分片使用集群名加冒号和编号。保持拓扑和分片顺序稳定。
4. 调用 [POST /api/v1/interface-monitor/skill-runtime/refresh](interface-monitor-api.md) 指定上海时间范围，逐日补算历史。按事件发生时间选批次并完整重算，补算不推进常规检查点。调用空对象按入库时间推进，每次每片最多十二个五分钟窗口，重叠两分钟，保留一分钟延迟。首次初始化取两张事件表最早入库时间与安全截止时间的最小值。历史迁移用发生时间填入库时间，首次初始化前导入长历史会产生相应增量积压。
5. 同批事件跨度和迟到均不得超过 24 小时。每页最多一万批次，每组最多五百批次，按[固定日期规则](skill-runtime-detail-design.md)重算。接口执行独立按每段变化的调用阶段重算，记录所有受影响的桶。若更早事件迟到，原桶与新桶都重算，消失的旧分组写零。补算只为完整包含的闭合桶新增覆盖。增量发布本次闭合的桶，受影响的已覆盖桶同步更新。
6. 分片检查点 `monitor_runtime_refresh_v2` 通过条件更新取得写入权并分配单调版本。失败后核查已提交分片。若 running 仍为 1，先隔离旧执行者，确认 ClickHouse 查询和写入已停止、副本追平，再按分片及原版本条件解除占用，保留版本和时间。重试原补算区间或继续增量。已有明细缺失检查点时从备份恢复，禁止从零覆盖。没有运行时旧架构开关。

## 已有 v2 表升级

批量分钟表仅统计 HTTP 耗时。已部署旧版 v2 表时，先部署显式列写入的后端，确认所有旧写入者已停止，核对历史耗时样本均为 HTTP 口径。混有其他口径时先按事件发生日补算并核对。随后在各节点更新分布式表，每个复制分片在一个副本上更新本地表。新建表无需执行此步骤。

```sql
ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_minute_all_v2 DROP COLUMN IF EXISTS http_latency_only;
ALTER TABLE LQ13_DataGovernance.interface_monitor_batch_minute_v2 DROP COLUMN IF EXISTS http_latency_only;
```

## 本机造数

五个脚本只用于本机，写入 v2 分布式入口。执行后等待写入可见，调用 `/skill-runtime/refresh` 按样例发生时间补算。固定日期样例不能依赖无参增量发现。

- [批量请求](../database/clickhouse-monitor-batch-local-seed.sql)先生成最近八天的入口和终态，再执行[关联接口](../database/clickhouse-monitor-batch-local-interface-seed.sql)。
- [缓存命中](../database/clickhouse-monitor-cache-hit-local-seed.sql)使用 2026-11-27。
- [跨日链路](../database/clickhouse-monitor-external-trace-local-seed.sql)和[复杂链路](../database/clickhouse-monitor-external-trace-complex-local-seed.sql)覆盖 2026-12-14 至 2026-12-15，补算结束时间取 16 日零点。

## 本机验证记录

本机单分片 local_monitor 使用 ReplacingMergeTree。2026-11-19 至 2026-12-31（不含）补算后，任务 292、模块 2409、链路 369、批量调用 2444、报文 47 行。接口阶段按键去重后 START 15512、FINISH 15511，与十分钟表计数一致。生产仍需验证多副本可见性、跨片合并、峰值内存和读放大，特别是按日回读阶段及大批次重算。
