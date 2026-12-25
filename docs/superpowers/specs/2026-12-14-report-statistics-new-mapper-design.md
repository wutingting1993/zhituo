# 报表统计 SQL 新 Mapper 设计

**状态：** 设计稿，尚未实施  
**目标：** 保留现有分阶段 ReportMapper，为报表页面已确认的统计口径新增独立 Mapper，并切换当前页面统计到新查询。

## 目标与边界

- 旧 Mapper 文件重命名为 LegacyReportMapper.java 与 LegacyReportMapper.xml；旧接口和 SQL 内容原样保留，不在旧文件上编辑优化 SQL。
- 新建 ReportStatisticsMapper.java 与 ReportStatisticsMapper.xml，承载已审阅的新 SQL。
- 页面请求继续经过现有 Controller、Application Service、ReportDataSupport 边界；HTTP 路径和请求响应字段保持兼容，除非实施时发现单技能参数契约必须同步调整。
- 当前页面使用已核准的 active SQL。规划视角 tab 继续隐藏；规划视角旧 SQL 保留在 Legacy Mapper，恢复前另行复核。
- 不改表结构，不新增索引，不改无关接口或报表。

## 代码现状

Mapper 接口位于 src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportMapper.java，XML 位于 src/main/resources/mapper/report/ReportMapper.xml。接口包含过滤选项、分阶段排程/目标/任务/执行/结果/行为查询，以及汇总、维度聚合和技能参与度查询。

ReportDataSupportImpl 注入当前 Mapper，负责 PO 到领域对象转换和分批查询编排。ExecutionReportApplicationServiceImpl 通过 ReportDataSupport 提供执行概览、支行、走势、排行榜及经理/技能抽屉；ReportApplicationServiceImpl 提供顶部统计。规划相关服务也使用该数据支持接口。因此切换点放在基础设施适配层，应用服务不直接依赖 Mapper 或 PO。

## 设计

### Mapper 隔离和命名

移动并重命名：

- infrastructure/report/dao/mapper/ReportMapper.java → infrastructure/report/dao/mapper/LegacyReportMapper.java
- resources/mapper/report/ReportMapper.xml → resources/mapper/report/LegacyReportMapper.xml
- XML namespace 改为 com.cmbchina.infrastructure.report.dao.mapper.LegacyReportMapper。旧 SQL statement、动态条件、resultType 和 SQL 片段保持不变。

新增：

- infrastructure/report/dao/mapper/ReportStatisticsMapper.java
- resources/mapper/report/ReportStatisticsMapper.xml

新 XML namespace 指向新接口，只包含核准的新 SQL。

### 新 Mapper 查询分组

1. **排程/分发事实：** 顶部规划数、覆盖支行数、涉及技能数，以及页面维度所需规划/技能排程数。只有机构筛选需要人员归属时才关联分发目标与用户；不为无归属条件的排程统计强加关联。
2. **成功推荐事实：** 任务数、推荐客户数、同范围去重 tenant_id 数；按日、支行、经理或技能分组。任务数为 COUNT(DISTINCT CONCAT(r.trace_id, r.custuid))，推荐客户数为 COUNT(DISTINCT r.custuid)，经理数为 COUNT(DISTINCT r.tenant_id)，并保留排程日、成功结果过滤。
3. **行为与接触事实：** 按页面目标粒度用一个条件聚合查询。查看为 preview_view 且 template_type=sub；洞察仅 button_type=insight；电访仅 button_type=phone。接触按 contact_cnt 原口径：button_click 且按钮 insight/plan，或 preview_view 且 sub。接触通过 LEFT JOIN swe_skill_contact_detail d ON d.click_id=a.id，并用 COUNT(DISTINCT CASE WHEN ... THEN d.cust_uid END)；WHERE 使用行为事件并集，不过滤无接触行为。行为客户按 a.customer_id 去重，接触客户按 d.cust_uid 去重。

具体 SQL 以[全量口径复核](../../../../docs/optimized-sql-review/sql-consistency-and-index-review.md)、[逐项 SQL 文档](../../../../docs/optimized-sql-review/README.md)及各页附件为准。不能从旧 Mapper 自动抽取并改写后宣称符合新口径。

### 调用与 DTO 映射

沿用 ReportDataSupport 作为数据读取边界。在 ReportDataSupportImpl 注入 ReportStatisticsMapper，将当前页面读方法切换到新查询，并映射到现有 ReportAggregate、ReportStatistics 或明确的页面 PO。规划视角旧读方法继续调用 LegacyReportMapper。

比例、人均、每任务推荐数和漏斗流失由既有应用服务根据相同范围基础数计算。支行比较使用已确认的整体支行率，机构复合键为 bbk_id + org_id。排行榜只叠加日期和分行筛选。不同粒度的 DISTINCT 结果不可相加得出总计。

技能筛选使用单个 c.sence_id = :skillId，不使用 IN。当前请求 DTO 是 skillIds 列表；为保持 JSON 兼容，初始实现将空列表映射为无技能条件、单元素映射为一个标量，超过一个值由参数校验拒绝。若实施前发现公开接口已改成标量，则按接口文档并同步更新契约。

### SQL 和性能约束

- 只使用数据源说明中真实存在的索引，不在实现中强制索引。
- execute_day 使用范围条件；事实时间列保持半开区间，事实时间列本身不套函数。
- 移除 SQL 显式 COLLATE 不代表跨排序规则连接一定命中索引；保持核准语义，实际执行计划另行验证。
- DDL 将 swe_cron_jobs.skill_ids 描述为可逗号分隔多技能，但已审阅 SQL 使用等值关联。实施前核对写入数据是否保证单技能；不能静默改成 FIND_IN_SET。
- 索引建议需经真实 EXPLAIN 单独评审，不随 Mapper 开发自动建索引。

## 调用关系

ReportController → 当前 Application Service → ReportDataSupport → ReportDataSupportImpl → ReportStatisticsMapper（当前页面统计）或 LegacyReportMapper（保留的旧规划/筛选路径）。

## 兼容、切换与回滚

旧 SQL 通过文件重命名完整留存。切换由 ReportDataSupportImpl 的方法委托控制，不改变接口路径和响应 DTO。若新查询验证失败，可将对应适配方法切回 LegacyReportMapper。只有确认无调用方且用户另行授权后，才考虑删除 Legacy Mapper。

## 验收标准

1. 重命名后的 Java/XML 能由 MyBatis 正确加载，旧 SQL statement 保留。
2. 新 Mapper 只包含核准的新查询；合并查询一次返回对应的条件计数，共享指标不重复执行。
3. 当前页面接口字段兼容；规划 tab 仍隐藏且前端不请求该视角。
4. 查询口径逐项符合 SQL 文档；比例和人均复用基础计数。
5. Mapper XML、Java、PO 映射、API 字段和单技能绑定通过静态检查与目标构建。数据库计数结果与索引命中需要测试库对照/EXPLAIN 验证，不能用编译通过代替。
