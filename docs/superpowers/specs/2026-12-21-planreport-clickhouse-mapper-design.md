# PlanReportNext 报表 ClickHouse Mapper 设计

## 目标

将 PlanReportNext 的报表数据查询改为通过新增 ClickHouse Mapper 读取 `zhituo_skill_detail_all` 分布式表，同时保留现有 TDsql/MySQL Mapper 文件和候选项接口实现。

## 范围

- CK 查询接口：`/reports/summary`、`/reports/execution-overview`、`/reports/execution-branches`、`/reports/execution-branches/managers`、`/reports/execution-branches/skills`、`/reports/execution-trend`。
- `/reports/filters` 及其分行、支行、技能和等级候选查询继续使用现有 MySQL/TDsql 实现。
- 现有 `ReportStatisticsMapper`、`LegacyReportMapper` Java/XML 文件保留；通过数据支持层将当前报表统计调用路由到新增 CK Mapper。
- CK 数据读取使用 `zhituo_skill_detail_all FINAL`。允许按 ClickHouse 22.3 兼容性和执行成本选择内嵌查询或 `WITH`；查询参数必须绑定，不拼接用户输入。
- API 路径、请求字段、响应字段和错误契约不变。候选项没有 CK 事实时仍保留候选项；报表事实为空时按现有规则返回零值、null 或空列表。

## 组件与数据流

新增报表 CK Mapper 接口及 XML，沿用项目现有独立 ClickHouse MyBatis 会话配置和 ClickHouse 连接参数。CK Mapper 将从宽表读取页面统计所需的整体聚合、维度聚合、支行分页/榜单、经理/技能明细及技能选项、机构名称和趋势数据。`ReportDataSupportImpl` 保留旧 Mapper 注入用于候选查询和既有非 PlanReportNext 流程；summary 及执行视角的当前报表路径改用 CK Mapper。

所有从 CK 表发出的查询均使用 `FINAL`。页面筛选映射到 `execute_date`、`first_bbk_id`、`org_id`、`pst_lvl`、`skill_id`。支行下钻增加 `scopeBbkId` 和 `scopeOrgId`。SQL 以 CK 表中已存动作、客户、技能及经理字段按当前 API 口径重新去重，不将子分组相加作为整体汇总。

## 验证

新增 Mapper XML 映射和 SQL 参数的自动化检查，验证 statement 可被 ClickHouse MyBatis configuration 解析，统计 SQL 指向 `zhituo_skill_detail_all` 且使用 `FINAL`，候选 Mapper 仍存在。运行项目后端 verify、编译及架构检查。当前本地任务不假定有可访问的 ClickHouse 实例；如无 CK 连接配置，报告 SQL 的生产执行效果待目标环境验证。

## 明确保留的限制

单表查询不能恢复 CK 加工未写入的未执行排程。ReplacingMergeTree 排序键 `(trace_id,cust_uid,skill_id)` 也可能合并动作明细；`FINAL` 按用户要求使用，但不会让已被错误替换掉的动作恢复。实施不删除 TDsql Mapper，也不迁移 `/reports/filters`。
