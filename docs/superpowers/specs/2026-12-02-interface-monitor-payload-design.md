# 请求链路正文存储设计

## 已确认范围

`interface_monitor_payload` 只存批量 HTTP 请求和上游调用的正文。每个节点实例有一行 `REQUEST` 和一行 `RESPONSE`。HTTP 入口和 HTTP 响应是同一个 HTTP 节点的两个采集时点。最终响应体取服务端实际写出的 HTTP 正文。

时间线按 HTTP 请求、接口执行、实际缓存读取和上游尝试展示。规则结果随关联的接口执行查看。调用前失败且没有关联执行的规则结果显示在 HTTP 请求详情中，规则筛选仍沿用已有事件及关联。接口执行、缓存读取和规则事件都无需在正文表写入占位行。

## 表模型

| 字段 | 类型 | 语义 |
| --- | --- | --- |
| `batch_id` | `String` | 批次 ID |
| `trace_id` | `Nullable(String)` | 批次的跟踪 ID，从采集上下文带入。无跟踪 ID 时为空，同一跟踪 ID 可关联多个批次 |
| `batch_date` | `Date` | 批次开始日期，跨午夜的响应仍归入原批次分区 |
| `node_kind` | `LowCardinality(String)` | `HTTP` 或 `UPSTREAM` |
| `node_id` | `String` | `HTTP` 存批量入口路径 `/batch-query` 或 `/batch-query/details`，`UPSTREAM` 存配置接口 ID |
| `attempt_id` | `String` | `HTTP` 存 `batch_id`，`UPSTREAM` 存实际发送的尝试 ID。同一节点的请求行和响应行均填写同一个值 |
| `execution_id` | `Nullable(String)` | 上游尝试的父接口执行 ID |
| `direction` | `LowCardinality(String)` | `REQUEST` 或 `RESPONSE` |
| `occurred_at` | `DateTime64(3, 'Asia/Shanghai')` | 对应正文的采集时间 |
| `body` | `Nullable(String)` | 完整应用层字节的 Base64 文本。正文不可用时为空 |
| `body_status` | `LowCardinality(String)` | 正文可用性，见下表 |
| `content_type` | `Nullable(String)` | 正文媒体类型，已知时保留字符编码 |
| `byte_count` | `Nullable(UInt64)` | 已完整收到的正文长度，单位为字节 |
| `sha256` | `Nullable(String)` | 完整正文的字节校验值 |

逻辑唯一键及排序键均为 `(batch_id, node_kind, attempt_id, direction)`。`PARTITION BY batch_date` 按日分区。采用与现有监控表一致的 `ReplicatedReplacingMergeTree` 和按 `batch_id` 分片的分布式查询表，兼容 ClickHouse 22.3.2.1。读取时需要显式去重，并以同一个逻辑键和固定批次分区重投，保证后台合并前仍只返回一个方向一条记录。

`trace_id` 用于链路关联，`node_id` 用于识别批量入口或配置接口。同一个上游接口重试时，保留相同的 `node_id`，通过不同的 `attempt_id` 区分。

| `body_status` | 展示语义 |
| --- | --- |
| `CAPTURED` | 已完整采集。正文全部到达并成功落库，长度和校验值一致 |
| `EMPTY` | 已观察到零字节正文 |
| `NOT_RECEIVED` | 调用已经结束，此方向的正文未收到，例如上游超时前未接收到响应 |
| `NOT_CAPTURED` | 本次事件有记录，正文采集未开启或现有数据源未提供正文 |
| `INCOMPLETE` | 只收到部分正文，或传输分片缺失、校验失败。按不完整状态返回，不能作为完整正文展示 |

尚未收到正文事件时，详情展示「正文尚未入库」。查不到历史记录时展示「暂无正文」。两种情况均不推断为空正文。

## 采集和入库

- 批量 HTTP 复用 Servlet Filter 捕获的应用层字节。请求采集保留原始字节及格式，最终响应取实际写入服务端响应流的正文。响应写出中断时保留写出结果，并将不完整的正文标为 `INCOMPLETE`。
- 上游由 HTTP 客户端按实际发送尝试采集。每次重试使用独立的 `attempt_id`，请求和响应使用同一个尝试 ID。缓存命中且没有回源时无上游正文记录。
- 正文走独立于阶段事件的 Topic，经 Kafka 和 Flink 写 ClickHouse。生产者按 Base64 字符串分片，Flink 核对分片数量并按顺序重组。ClickHouse 以解码后的字节校验长度和 SHA-256，每个方向只保留一条逻辑正文记录。正文发布失败仍可通过已有阶段事件查看请求状态。
- 现有 `BATCH_RECEIVED.requestBody` 是通过入口校验后重新序列化的 JSON。目标环境若已部署 `interface_monitor_batch`，可按 `batch_id` 提供标注来源的历史快照。该历史快照无法证明与原始 HTTP 字节一致。历史响应和上游正文仅在有可靠来源且能按原标识关联时回填。

## 查询和展示

链路列表按现有元数据筛选。正文查询必须传入 `batchDate`，格式为 `yyyy-MM-dd`，使用列表中批次开始时间对应的日期。查询首先对 `batch_date` 做精确匹配，再用批次、节点类型和 `attempt_id` 定位两行。HTTP 请求的查询参数 `attempt_id` 使用批次 ID，上游尝试使用实际尝试 ID。请求体和响应体可以分别折叠，有可读取的正文时支持复制。普通应用日志记录正文标识、长度和采集状态。正文查询复用现有接口监控访问权限。

正文与链路元数据可分别配置保留周期。正文保留天数由部署环境确认，正文过期后仍可查看尚在保留期内的时间线。

## 验收示例

一个批量请求 `B001` 触发配置接口 `I001` 的一次执行，跟踪 ID 为 `T001`。缓存未命中，上游第一次发送超时，第二次返回完整响应。正文表逻辑上有六行。

| `node_kind` | `node_id` | `trace_id` | `attempt_id` | `direction` | `body_status` |
| --- | --- | --- | --- | --- | --- |
| `HTTP` | `/batch-query` | `T001` | `B001` | `REQUEST` | `CAPTURED` |
| `HTTP` | `/batch-query` | `T001` | `B001` | `RESPONSE` | `CAPTURED` |
| `UPSTREAM` | `I001` | `T001` | `A001` | `REQUEST` | `CAPTURED` |
| `UPSTREAM` | `I001` | `T001` | `A001` | `RESPONSE` | `NOT_RECEIVED` |
| `UPSTREAM` | `I001` | `T001` | `A002` | `REQUEST` | `CAPTURED` |
| `UPSTREAM` | `I001` | `T001` | `A002` | `RESPONSE` | `CAPTURED` |

另外验证长正文逐字节读取、跨午夜响应、分片乱序或缺失、Kafka 重投、空正文、缓存命中未回源，以及调用前规则失败。关联约束以[现有请求链路实施计划](../plans/2026-12-02-request-trace.md)为基础，正文范围以本文为准。
