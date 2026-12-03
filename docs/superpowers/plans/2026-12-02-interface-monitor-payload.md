# 请求链路正文实施计划

以[正文存储设计](../specs/2026-12-02-interface-monitor-payload-design.md)为准，在当前分支实施。

- [x] 在 ClickHouse 增加按 `batch_date` 日分区的正文表。本机 22.3.2.1 核对了重复投递、跨午夜响应、按日期读取和长正文完整性。
- [x] 引擎复用 HTTP Filter 和上游尝试上下文，使用独立正文 Topic。Flink 映射按分片序号重组，ClickHouse 表包含长度和 SHA-256 约束。
- [x] 复用接口监控访问路径，增加必传 `batchDate` 的按节点正文查询并同步接口文档。
- [x] 抽屉选择 HTTP 请求或上游尝试时按需读取正文。本机浏览器使用合成正文验证了读取、折叠和完整复制。
- [x] 运行引擎和智拓的 JDK 8 编译、智拓 Java 校验和架构检查，以及前端类型、Lint、组件注册检查和构建。
- [ ] 在目标环境配置 `INTERFACE_MONITOR_PAYLOAD_KAFKA_TOPIC`、Flink 正文源和支持更新流的目标映射，核对分片乱序、重复和缺失。从真实引擎请求验证 Kafka、Flink 和 ClickHouse 的完整写入。正文保留周期按环境确认。
