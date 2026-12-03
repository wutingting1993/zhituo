# 请求链路追踪实施计划

> 逐项执行并检查交付结果。实施使用 superpowers:executing-plans；测试权限和质量门禁按各仓库约束执行。
>
> 本文件记录初版实施计划。当前范围已取消规则 ID 筛选、规则明细和独立规则事件表，查询及部署以[当前接口文档](../../interface-monitor-api.md)为准。

**目标**　从接口监控定位一笔批量请求，查看该批次的 HTTP 生命周期、规则结果、接口执行、缓存和上游尝试。

**架构**　复用引擎的 Servlet Filter 和 Kafka → Flink → ClickHouse 明细链路。智拓按批次检索明细，同时批量关联配置库中的专家、接口名称。RmReport 在接口监控页内接入筛选列表和右侧详情抽屉。

**技术栈**　Spring WebFlux / Tomcat、Kafka、Flink、ClickHouse 22.3.2.1、Spring MVC / MyBatis、React 18 / TypeScript / Ant Design。

**已确认设计**　`batchId` 标识一次请求，`traceId` 可空且可以关联多个批次。批量监控与链路展示统一使用 Filter 入口至服务端 HTTP 交换终态的总耗时。列表开始时间采用 `yyyy-MM-dd HH:mm:ss.SSS`，表头为「开始时间」。支持专家、接口名称或 ID，跟踪 ID、批次 ID、规则 ID、错误码精确匹配，错误摘要按字面包含匹配。多个条件同时生效，规则、接口、错误条件共同匹配同一规则项、接口执行或上游尝试的关联路径。列表每批次一行，抽屉显示完整可用链路和专家、接口信息。

## 全局约束

- HTTP 总耗时以服务端为边界。业务结果、HTTP 状态码、写出结果分别记录。异步取消保留终态，沿用现有排除取消样本的耗时统计规则。
- 复用事件重发时的 `eventId`。从批内去重的接口执行到规则项的关联可一对多。重复的 `ruleId` 通过请求中的 `queryIndex` 区分。
- 报头、正文和异常信息进入链路查询前执行字段限制与脱敏。请求或响应快照缺失、超限或无法关联时显示实际覆盖情况。
- ClickHouse 兼容 22.3.2.1。参数绑定并限制时间窗和分页。新增或变更 API 时在同一任务更新接口文档。
- 只执行各仓库允许的编译、静态检查、架构检查及必要验证。新增或运行单元、端到端测试按仓库规则另行取得确认。

## 任务一　采集批次、规则和 HTTP 终态

**改动位置**　api-config 下的 `backend/engine-service/src/main/java/com/cmbchina/`，涉及 `api/filter/ApiLoggingFilter.java`、`api/filter/BatchLoggingResponse.java`、`infrastructure/config/EngineTomcatConfiguration.java`、`api/controller/BatchQueryController.java`、`application/impl/BatchQueryService.java` 和 `application/monitor/` 中现有监控事件及上下文。

- [ ] Filter 在两个批量入口创建请求级采集上下文。上下文携带 `batchId`、墙钟入口时间与单调时钟起点。Controller 从 Servlet 请求属性读取同一上下文，在解析与校验前尽早补充可取得的 `traceId`，校验通过后补充专家和版本。
- [ ] Filter 管理 `BATCH_STARTED` 与 `BATCH_FINISHED` 的发布时机。为开始事件保留原始入口时间，专家归属在校验后确定，提前失败时以未归属记录。Controller 仅回填业务阶段和结果。对响应写入、刷新、处理错误及 Servlet 异步异常保留原因，最终只发布一次终态。
- [ ] 扩充事件契约，使用明确的 HTTP 耗时口径标识，保留 `schemaVersion`。终态提供 `batchId`、`traceId`、`occurredAt`、`elapsedMillis`、`businessOutcome`、`httpStatus`、`writeOutcome` 和可空的错误码、错误摘要。已提交 HTTP 200 后发生写出异常时保留实际状态码及异常；证据不足时使用未知状态。
- [ ] 规则终态提供 `batchId + queryIndex`、`ruleId`、结果及错误详情。通过同一查询项与实际执行的稳定 ID 建立关联，保留共享执行和重试产生的不同关联。接口与上游终态补充已观测到的脱敏错误码和摘要。
- [ ] 验收入口失败、部分失败、响应写出异常、异步取消、重复规则 ID、共享接口执行。核对每批次恰有一个入口和一个可观测终态，业务成功与写出异常可以并存。

## 任务二　落表与 HTTP 耗时切换

**改动位置**　api-config 的 `sql/flink/interface_monitor_kafka_to_clickhouse.sql`、`sql/clickhouse/interface_monitor_batch_lifecycle_schema.sql`、`sql/clickhouse/interface_monitor_schema.sql` 及对应迁移。zhituo 的 `database/clickhouse-monitor-batch.sql`、`database/clickhouse-monitor-local.sql` 和 `src/main/resources/clickhouse/MonitorStatisticsMapper.xml`。

- [ ] 在现有生命周期表保存跟踪标识、HTTP 终态和耗时口径。保留接口执行明细并补充错误字段。新增规则事件明细保存规则终态和执行关联，沿用现有事件采集通道。同一查询项关联多次配置执行时，关联记录按 `batchId + queryIndex + executionId` 保留。
- [ ] 实施前核对实际部署的请求、响应表及关联键。能按 `batchId`、`executionId` 或 `attemptId` 确定归属的快照按节点读取。缺少可靠关联的阶段标明快照不可用，原型中展示的模拟正文不作为真实数据依据。
- [ ] 批量分钟重算用入口时间归入开始桶，用 HTTP 终态时间归入完成桶。耗时累计、样本数及百分位状态仅消费能确定为 HTTP 总耗时的已完成样本。既有计数继续使用既有分类口径。
- [ ] 切换顺序为迁移表结构、发布 Flink 映射、发布引擎采集、重算分钟统计。跨切换窗口的耗时接口使用可确认的 HTTP 样本并标识其覆盖。没有可用样本时返回空值。对落地前已发布的旧分钟统计，从原始事件重算或按切换边界隔离旧耗时状态。
- [ ] 在 ClickHouse 22.3.2.1 核对重复投递、迟到和跨午夜结束。重复行去重后再计数。早于切换且只有 Controller 耗时的分钟不得影响 HTTP 平均值和 P95。

## 任务三　提供列表与详情查询

**改动位置**　zhituo 的 `InterfaceMonitorController.java`、`MonitorApplicationService.java`、监控应用服务及 DTO、ClickHouse 查询 Mapper、`MonitorNameMapper.java` 与 `src/main/resources/mapper/monitor/MonitorNameMapper.xml`、`docs/interface-monitor-api.md`。

- [ ] 新增 `POST /api/v1/interface-monitor/traces/query`。输入 `startTime`、`endTime`、可选分页游标和页大小，以及 `traceId`、`batchId`、`ruleId`、`errorMessage`、`errorCode`、`expert`、`interface`。两种名称条件在配置库解析为 ID，完整 ID 可直接参与匹配，配置删除后仍能按已记录的 ID 查询。
- [ ] 在时间分区内按开始时间筛选批次。先从批次和子事件找候选，再按 `startedAt DESC, batchId DESC` 执行游标分页。专家条件作用于批次，接口、规则和错误条件沿已有显式关联求交。返回 `items` 和可空的 `nextCursor`。每项提供批次和跟踪 ID、开始时间、入口、专家及版本、关联接口摘要、业务/HTTP 结果、可空的 `httpElapsedMillis`、错误摘要及 `matchedNodeKey`。关联信息只批量补充当前页。
- [ ] 新增 `POST /api/v1/interface-monitor/traces/detail`。用 `batchId` 和列表返回的 `startedAt` 限定批次及分区范围，补读其已落库的后续阶段。返回批次摘要、专家、去重接口清单、节点及父级和规则执行关联、各节点时间和状态、错误摘要及按可用性返回的脱敏快照引用。快照按已核实的存储方式接入，列表查询不读取正文。
- [ ] 同步接口文档。沿用监控响应信封及参数错误 10000、数据源错误 10006。补齐字段的类型、可空、分页、名称匹配、错误匹配、日期窗口、覆盖口径及请求响应示例。默认前端查最近 24 小时。最大查询窗和页大小以 ClickHouse 验证结果定值后写入文档。
- [ ] 验收相同跟踪 ID 对应不同批次、同批不同接口的错误不可交叉命中、专家和接口名称或 ID 可以筛选、缺失字典回退到 ID，以及缓存命中时没有虚构的上游请求。

## 任务四　接入 RmReport 请求链路视图

**改动位置**　RmReport 的 `src/pages/InterfaceMonitor/index.tsx`、`data/api.ts`、`types.ts`，新增请求链路视图和详情抽屉组件及其 `component.meta.ts`，按项目流程生成组件注册表。

- [ ] 在现有接口监控的 Tabs 中加入「请求链路」，用项目现有 Ant Design 控件实现筛选、结果表和右侧 Drawer。沿用已确认的时间格式、入口标识和 HTTP 总耗时列。专家和接口单独显示名称并保留 ID。查询、重置和翻页以已应用的筛选条件为准。
- [ ] 点击跟踪 ID 或批次 ID 按对应 `batchId` 取详情。按 `matchedNodeKey` 定位命中，仍展示可关联的其他节点。抽屉显示专家版本、全部去重接口及时间线，分别呈现加载失败、无匹配、缺终态和快照不可用。关闭后保留列表、分页和筛选，并恢复触发控件焦点。
- [ ] 接通批量监控的 HTTP 耗时字段释义和新口径覆盖提示。用项目已配置的组件元数据生成/校验、lint、typecheck 和构建命令检查。
- [ ] 验收「财富顾问 + 客户风险等级查询」筛选、按错误定位到规则、同一跟踪 ID 打开两个不同批次，以及关闭抽屉恢复同一筛选结果。

## 验收和权限

- Java 修改分别按目标仓库规定运行针对本次文件的 `java-quality.sh verify`、业务编译和架构检查。运行前从各仓库核对实际构建入口和模块路径。
- RmReport 运行 `npm run meta:registry`、`npm run meta:check`、`npm run lint`、`npm run typecheck` 和 `npm run build`，并按仓库要求核对 Chrome 108 下的布局与交互。
- 当前会话可写入 zhituo 和 api-config 的 `backend/engine-service`。实际 Flink/ClickHouse 脚本位于 api-config 的 `sql/`，实际接口监控前端位于 `智拓报表前端/RmReport`，这两处在现有可写根之外。进入相应实施任务前需通过工作区权限流程取得写入权限。
