# 任务表与结果索引表关联排查（2026-12-14）

当前页面所有经任务表查询结果索引的指标均采用 `r.job_id = j.id`，不再限制结果技能等于排程技能；推荐计数和人数计数的CASE条件也已去掉。排程到任务的 `j.plan_id=c.plan_id AND j.skill_ids=c.sence_id` 保留。

## 统一SQL

```sql
SELECT COUNT(DISTINCT CONCAT(r.trace_id, r.custuid)) AS task_cnt,
       COUNT(DISTINCT r.custuid) AS recommended_customer_count,
       COUNT(DISTINCT r.tenant_id) AS manager_count
FROM swe_plan_sence_cron c
JOIN swe_cron_jobs j ON j.plan_id = c.plan_id AND j.skill_ids = c.sence_id
JOIN swe_cron_result_index r ON r.job_id = j.id
 AND r.execution_at >= CAST(c.execute_day AS DATE)
 AND r.execution_at < DATE_ADD(CAST(c.execute_day AS DATE), INTERVAL 1 DAY)
WHERE c.execute_day >= :startDate AND c.execute_day <= :endDate
  AND j.source_id = 'RMASSIST' AND j.status <> 'deleted'
  AND r.result_type = 'plan' AND r.is_latest_success = 1 AND r.status = 'SUC';
```

选择技能仍筛排程c.sence_id；机构及等级通过任务经理关联用户。所有分组都由相同结果集合独立去重，不累加子分组代替整体。

## 受影响指标

| 页面位置 | 指标 |
|---|---|
| 顶部卡片 | 任务数、人均任务数、推荐客户数、人均推荐客户数、查看率/接触率分母 |
| 执行链路概览 | 任务下发、推荐客户数、经理数、人均任务/推荐/接触、每任务推荐客户数、四率分母及依赖基础计数的流失指标 |
| 支行执行明细 | 任务数、推荐客户数及四率分母 |
| 执行走势 | 每日任务数、推荐数及四率分母 |
| 两个排行榜 | 推荐客户数、查看率分母及由此决定的排名 |
| 客户经理抽屉 | 汇总/逐经理任务数、推荐数、人数及各率分母 |
| 技能抽屉 | 汇总/逐技能任务数、推荐数、人数及各率分母 |

人均任务数、人均推荐客户数、人均接触客户数共用结果去重tenant_id人数。原本为任务数单列的taskUserCount已移除，不增加响应字段或SQL调用。查看/洞察/电访/接触的基础数量不读取结果索引，基础数量不随本条件改变；对应率因推荐分母变化而重新计算。规划数、涉及技能数、覆盖支行数不读取结果索引。

## 代码与文档范围

新Mapper的resultStatsQuery作为共享成功结果片段被总计、日期、机构、经理、技能、分页支行和排行榜复用；已删除结果技能投影及相关条件聚合。两个应用服务均复用同一userCount计算人均值。

两个页面逐项SQL目录中的03、09、10、11、12、13、15、16及合并附件已同步。14规划抽屉的SQL样例也统一关联条件，但规划页面仍隐藏。

LegacyReportMapper及旧planreport-metrics系列快照按此前要求保留原文，不是当前执行视角活动指标的查询入口。旧路径仍有按结果技能关联的历史SQL；重新启用前须按当前规则迁移到新Mapper。历史索引评估和source-snapshot等记录保留原版本，不作为本轮新查询。

## 验证边界

本地Mapper检查和SQLite渲染SQL样例覆盖结果技能匹配/不匹配/为空、重复行、日期与状态条件、机构等级技能筛选、多种分组、分页和排行榜。SQLite只验证适配后的查询语义。Java编译、MySQL结果对照与EXPLAIN须单独验证。
