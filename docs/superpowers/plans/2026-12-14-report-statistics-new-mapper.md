# 报表统计新 Mapper 实施方案

> **For agentic workers:** 实施时按任务顺序执行并逐步核验。遵守 zhituo/AGENTS.md 和 zhituo/docs/standards/backend.md。

**Goal:** 保留原报表 Mapper 查询实现，并以新 Mapper 承载已审核的当前页面 SQL，保持页面接口契约与统计口径。

**Architecture:** 将 ReportMapper Java/XML 重命名为 LegacyReportMapper，旧 SQL 原样保留，仅更新 XML namespace。新增 ReportStatisticsMapper Java/XML。在 ReportDataSupportImpl 适配层将当前页面读路径逐步切换到新 Mapper，规划/未迁移旧读路径继续使用 Legacy Mapper。

**Tech Stack:** Java、Spring、MyBatis XML、ReportDataSupport、现有 PO/领域模型、Markdown 接口文档。

---

## 输入与范围

- 设计：[新 Mapper 设计](../specs/2026-12-14-report-statistics-new-mapper-design.md)
- SQL 基准：工作区 docs/optimized-sql-review/ 中的 01-card-plans、02-card-skills、03-card-tasks、04-card-customers、05-card-view、06-card-contact、09-execution-funnel、10-execution-branches、11-execution-trend、12-skill-ranking、13-attention、15-drawer-managers、16-drawer-skills 文档及 SQL 附件。
- 总口径：[全量 SQL 复核](../../../../docs/optimized-sql-review/sql-consistency-and-index-review.md)。当前只实施 active SQL；07/08/14 规划视角不启用，17/18 为历史/辅助查询。
- 开始写技能等值 JOIN 前，先核实 swe_cron_jobs.skill_ids 实际存储是否为单个技能 ID。若存在逗号分隔多值，暂停相关等值查询并报告，不改成 FIND_IN_SET。

### Task 1：重命名旧 Mapper，保留原查询

**Files:**
- Rename: zhituo/src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportMapper.java → LegacyReportMapper.java
- Rename: zhituo/src/main/resources/mapper/report/ReportMapper.xml → LegacyReportMapper.xml
- Modify: 新 XML 的 mapper namespace
- Modify: zhituo/src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportDataSupportImpl.java，仅将旧注入类型改为 LegacyReportMapper

- [ ] 保存旧 XML 的 select/sql statement id、Java 方法签名和文件哈希。
- [ ] 移动 Java/XML 文件；Java 类型改名。XML 只改 namespace；SQL、动态条件、resultType 和 SQL 片段不格式化、不修改。
- [ ] 更新 ReportDataSupportImpl 的旧 Mapper import/注入，保持调用不变。
- [ ] 搜索旧类名及 namespace；比较重命名前后 statement id 与 SQL 文本；检查 XML well-formed 并编译确认 MyBatis 可加载旧 namespace。

### Task 2：定义新 Mapper 与结果 PO

**Files:**
- Create: zhituo/src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportStatisticsMapper.java
- Create: zhituo/src/main/resources/mapper/report/ReportStatisticsMapper.xml
- Create/Modify as needed: zhituo/src/main/java/com/cmbchina/infrastructure/report/dao/po/ 下的明确统计 PO
- Modify only if needed: zhituo/src/main/java/com/cmbchina/infrastructure/report/dao/converter/ReportDataConverter.java

- [ ] 按排程/分发、成功推荐、行为接触三类事实定义方法；覆盖页面实际需要的总计、日期、支行 (first_bbk_id, org_id)、经理 tenant_id、技能 sence_id 粒度。
- [ ] 固定每个 SQL 参数、筛选、分组键、结果别名到 PO 字段的映射。使用明确 PO，不用 Map<String,Object>。
- [ ] 经理数固定来自成功结果 COUNT(DISTINCT r.tenant_id)，不改为分发目标人数。
- [ ] 保留 skillIds 请求字段兼容；空列表不加技能谓词，单元素绑定 sence_id 等值条件，多元素请求校验拒绝。SQL 中不使用技能 IN、foreach 或 FIND_IN_SET。

### Task 3：实现排程/分发及成功推荐 SQL

**Files:** ReportStatisticsMapper.java、ReportStatisticsMapper.xml

- [ ] 排程/分发按 swe_plan_sence_cron.execute_day 过滤，按审核口径统计 plan_id、sence_id、复合支行键。仅归属筛选需要时关联分发目标和用户。
- [ ] 成功推荐使用 c → j → r，保留 RMASSIST 来源、任务未删除、plan 结果、最新成功、SUC 状态及结果 execution_at 位于排程日半开区间。
- [ ] 同查询返回 task_cnt = COUNT(DISTINCT CONCAT(r.trace_id, r.custuid))、推荐客户 DISTINCT r.custuid、成功结果经理 DISTINCT r.tenant_id。
- [ ] 按日期、支行、经理、技能提供各页面需要的分组。总计不可通过分组 distinct 求和。A/B 版本只根据是否有机构/等级条件选择一版。
- [ ] 对照逐项 SQL，确认无行为事实连接、无规划 created_at 下界、无每天最新执行规则。

### Task 4：实现行为与接触条件聚合 SQL

**Files:** ReportStatisticsMapper.java、ReportStatisticsMapper.xml

- [ ] 查看用 preview_view + sub；洞察仅 button_type=insight；电访仅 button_type=phone，不额外添加 event_type 限制。
- [ ] 在事件表后 LEFT JOIN swe_skill_contact_detail d ON d.click_id=a.id。接触按既定 contact_cnt 条件及 COUNT(DISTINCT CASE WHEN ... THEN d.cust_uid END) 统计。
- [ ] WHERE 使用查看、洞察、电访与接触所需条件并集，不加 d.cust_uid 非空过滤。
- [ ] 保留排程 execute_day 范围、执行/点击事实半开区间、任务 id 与事件 cron_task_id 关联、trace 匹配。不使用每天最新执行。
- [ ] 为页面需要的总计、日期、支行、经理、技能粒度提供查询。技能抽屉仅查看/接触，排行仅查看；派生率/人均不新增查询。

### Task 5：逐用例切换基础设施适配层

**Files:**
- Modify: zhituo/src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportDataSupportImpl.java
- Modify only if required: zhituo/src/main/java/com/cmbchina/domain/report/support/ReportDataSupport.java
- Modify: ReportDataConverter.java
- Modify only if required by new base results: ReportApplicationServiceImpl.java、ExecutionReportApplicationServiceImpl.java

- [ ] 同时注入 LegacyReportMapper 和 ReportStatisticsMapper。将当前页面实际调用的 summary、aggregates、participation、执行维度读取切到新 Mapper；隐藏规划视角及尚未迁移的筛选/详情路径继续走 Legacy Mapper。
- [ ] 应用层按同范围基础结果计算率、人均、每任务推荐数和流失指标。零分母沿用 API 现有空值行为；按已确认机构整体率计算支行 benchmark；已删除均值列不恢复。
- [ ] 当前页面不调用技能分类查询；若 Legacy Mapper 仍被旧用例使用，保留其方法。
- [ ] 默认保持 Controller 路由和响应字段。若多技能校验或请求契约变化，更新 zhituo/docs/report-api.md 和相关接口验证文档。规划 tab 继续隐藏且前端不请求。

### Task 6：口径、API 和执行计划验证

**Files:**
- Modify when API contract changes: zhituo/docs/report-api.md 和相关接口验证文档
- Update with actual evidence: zhituo/docs/report-sql-validation.md 及相关执行/summary 验证文档

- [ ] 对照旧 Mapper 基线验证旧 SQL 保留；检查 XML 可解析、Mapper namespace 与接口方法匹配。新 SQL 与核准附件逐项对照字段、谓词、去重、粒度。
- [ ] 使用代表数据对照短/长日期、全局/分行/支行/等级/单技能、零结果、无行为、无接触、重复 trace/customer，验证分组总计不可通过 distinct 求和。
- [ ] 测试库确认 SHOW CREATE TABLE 和版本，对新查询代表参数执行 EXPLAIN FORMAT=JSON，记录 key、used_key_parts、rows 和连接顺序。只有执行计划证据支持时才单独提交索引变更。
- [ ] 按 zhituo/AGENTS.md 执行 bash scripts/java-quality.sh verify --changed、bash scripts/backend-gate.sh backend/ 和相关目标测试，确认 Java 质量、编译、架构检查及 Mapper 绑定。
- [ ] 更新 API/SQL 验证文档，区分静态检查、测试数据结果、实际执行计划，并记录未测范围；编译通过不代表数据库查询性能已验证。

## 切换顺序和完成条件

先重命名并验证 Legacy Mapper，再按事实组实现和验证新 Mapper，随后逐个切换 ReportDataSupportImpl 读方法。每组对照通过后才切换下一组。当前页面接口字段和口径核对通过后完成；Legacy Mapper 保留，不做删除清理。
