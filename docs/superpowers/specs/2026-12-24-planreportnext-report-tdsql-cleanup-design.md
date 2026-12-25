# PlanReportNext 旧报表 TDSql 查询清理设计

## 背景

`PlanReportNext` 是当前 `/` 路由使用的报表页面。页面实际请求筛选条件、顶部汇总、执行概览、支行执行明细、客户经理和技能下钻、执行走势及执行导出。执行类查询和汇总已由 ClickHouse Mapper 提供。

当前后端仍保留旧版规划覆盖、规划明细、规划来源和技能参与度接口及其 TDSql/MySQL 查询链。用户已确认这些旧接口与查询链作为废弃功能移除。筛选接口仍由当前页面调用，继续保留其机构、等级和技能选项查询。

## 设计

- 移除 `/plan-coverage`、`/plan-coverage/details`、`/plan-sources`、`/skill-participation` 、`/attention-branches` 和 `/execution-branch-rankings` HTTP 路由，以及相应应用服务、请求/响应 DTO、领域支持方法和仅供这些接口使用的查询转换代码。
- 从 `LegacyReportMapper` 和 `ReportStatisticsMapper` 删除只服务旧规划/参与度接口的 TDSql 方法及 XML SQL；保留 `/filters` 仍使用的机构、等级、技能查询方法。
- 保留当前页面使用的 `/filters`、`/summary`、执行概览、支行执行及下钻、执行走势和导出功能。需关注榜由 `/execution-branches` 的 `bottomRows` 返回，因此移除独立 `/attention-branches` 路由和其重复的 ClickHouse 聚合服务方法，但保留 `bottomRows` 查询。保留 ClickHouse Mapper 和当前任务数、点击次数口径。
- 更新 `docs/report-api.md`，移除已删除接口的契约说明和仅用于这些接口的历史内容；不改旧版前端备份和非报表模块。

## 验收

- 已移除路由不再出现在 Controller；相应 service 接口和实现、支持方法、Mapper 方法与 SQL 均无悬空引用。
- 当前 `/filters` 及 PlanReportNext 实际使用的 ClickHouse 查询调用链仍完整。
- 接口文档与 Controller 一致；Mapper XML 结构有效，后端静态检查和目标编译通过。

## 范围边界

本次不迁移 `/filters` 到 ClickHouse，不删除其 TDSql 查询；不删除 `/execution-branches` 的 `bottomRows`；不清理其他 ClickHouse 查询；不修改 PlanReportNext 页面或旧版 PlanReport 备份。

## 已批准的补充范围

移除独立 `/execution-branch-rankings` 路由及其专属应用服务、领域支持方法和响应类型。保留 `ReportClickHouseMapper.branchRankings` 供 `/execution-branches` 在 includeRankings=true 时返回 topRows、bottomRows。
