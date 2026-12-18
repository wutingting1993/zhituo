# 专家链路视图实施计划

依据[已确认方案](../specs/2026-12-17-expert-request-chain-design.md)，仅调整报表服务和前端接口调用监控页。外部采集按存量约定就绪处理。

1. 后端统计。沿用 InterfaceMonitorController 和监控分层，使用 ClickHouse 22.3.2.1 兼容查询。以 traceId 和 batchId 区分执行，以根事件决定时间、专家、终态。验证同一 Trace 多次执行、零批量、跨批次配置接口去重。
2. 追踪下钻。复用 MonitorTraceMapper.xml 和详情模型，按链路维度传递时间、专家、最终失败或配置接口条件。保留批次入口查询。同步 docs/interface-monitor-api.md，核对分母与下钻数量。
3. 前端 RmReport 的 InterfaceMonitor 入口保留批量和追踪组件，新增链路概览、趋势、覆盖率、专家汇总和展开。核对二级页签、筛选传递和返回状态。
4. 仅对本次 Java 文件执行 java-quality.sh verify，检查编译及架构。前端执行 npm run format:check、typecheck、lint、build。未获授权不新增或运行单元、端到端测试。
