> 2026-12-14 当前页面契约：summary、execution-overview、execution-trend、execution-branches 及经理/技能下钻不再返回 scheduledTaskCount、executedTaskCount、pendingTaskCount、failedTaskCount。summary 不再返回 mostUsedSkill 和机构均值/差值；支行执行明细不再返回 benchmark、差值及颜色状态；技能明细不再返回 categoryName。技能筛选支持多个 skillIds 元素，空数组表示全部。本文仅记录当前 PlanReportNext 使用的接口。

# 智拓报表接口文档

> 版本：v1 · 更新日期：2026-12-24 · 依据：当前 Controller、DTO 和应用服务实现。

## 1. 通用约定

- 基础路径：`/api/v1/reports`，部署地址由环境提供。
- 协议：HTTP/HTTPS；所有接口使用 `POST`，请求和响应均为 UTF-8 JSON。
- 请求头：`Content-Type: application/json`；建议 `Accept: application/json`。
- 所有接口必须提供 JSON body，检索全部候选项时传 `{}`；不从 URL 查询参数获取检索条件。
- 当前代码未声明认证头或认证机制，本接口文档不新增认证要求。
- 接口均只读，支行明细提供分页；数组无数据返回 `[]`，数量无数据返回 `0`。
- 必填日期及必填下钻机构不因空字符串规则变为可选；`skillIds` 不使用字符串 `""` 代替数组，不新增数组元素过滤。非空字符串保持原样，不自动去除空格。
- 日期格式 `yyyy-MM-dd`，指执行日期 execute_date，含开始日和结束日，开始日不得晚于结束日。
- 统计接口按所选执行日期及机构、等级、技能过滤 ClickHouse 执行明细；不额外限定最新一次执行。filters 候选项仍按各接口说明读取。
- 分行、支行、等级单选，技能支持多选；`skillIds` 传所选技能编号数组，`[]` 表示全部，仍兼容省略或null。多选按所选技能合并后统一去重：客户按客户标识、人员按人员标识去重，任务保持包含技能编号的现有去重键；率和人均值使用合并后的数量重新计算，不累加各技能结果。可选字符串字段未传、null或空字符串 `""` 均按未传处理。编号用于筛选和去重，名称仅展示。
- 查看率、洞察率、电访率、接触率均以推荐客户数为分母；例如 `62.5` 表示 `62.5%`，分母为0时为null，展示为“—”。
- 百分比、百分点差值保留两位小数，人均值四舍五入为整数，户/任务保留一位小数。JSON数值不保证保留尾随零。接触率可能超过100%，流失率可以为负。
- null与字段缺失含义不同：响应中的可空字段按实际序列化结果显式返回null。机构名称、人员名称和等级等来自可空数据库字段，可能为null。
- 各层级独立去重，不以每日、人员、技能或下级机构数值直接累加替代汇总。
- 所有接口均不校验分行与支行的归属关系；不匹配时正常执行查询，数量为0、列表为空，不返回机构归属错误。下钻必填、日期及“下钻机构超出顶部检索范围”的校验仍保留。机构记录不存在时，下钻响应保留请求编号，机构名称为null。filters按各候选项的独立联动规则返回，不保证所有候选数组同时为空。

## 统计实现说明

PlanReportNext 页面使用的 `/reports/summary`、`/reports/execution-overview`、`/reports/execution-branches`（含查看率 TOP10 和需关注支行）、`/reports/execution-branches/managers`、`/reports/execution-branches/skills`、`/reports/execution-export`、`/reports/execution-trend` 由 `ReportClickHouseMapper` 查询 ClickHouse 分布式表 `zhituo_skill_detail_all FINAL`。查询按请求日期及分行、支行、等级、技能条件过滤，在各响应粒度独立精确去重；总计不累加分组去重值。`/reports/filters` 的分行、支行、技能和等级候选项仍由现有 TDsql/MySQL Mapper 查询。`ReportFilterMapper` 统一承载 `/reports/filters` 使用的机构、等级、规划关联技能、全局技能和任务关联技能候选项查询。

| 接口 | CK Mapper 查询 |
| --- | --- |
| `POST /reports/summary` | `summaryStats` |
| `POST /reports/execution-overview` | `aggregateStats(TOTAL)` |
| `POST /reports/execution-branches` | `branchPage`、`branchCount`；`includeRankings=true` 时加 `branchRankings` |
| `POST /reports/execution-branches/managers` | `aggregateStats(TOTAL, MANAGER)`、`aggregateOptions(MANAGER_SKILL)`、`organization` |
| `POST /reports/execution-branches/skills` | `aggregateStats(TOTAL, SKILL)`、`organization` |
| `POST /reports/execution-export` | 一次请求内并行执行 `aggregateStats(BRANCH, EXPORT_SKILL, EXPORT_MANAGER, EXPORT_MANAGER_SKILL)`；全部数据直接从 ClickHouse 聚合，不逐支行调用下钻接口 |
| `POST /reports/execution-trend` | `aggregateStats(DAY)` |
| `POST /reports/filters` | 使用 `ReportFilterMapper` 查询候选项；机构、等级读取 `jkh_user_inf`，仅取 `sync_date` 等于数据库当前日期前两天（`yyyy-MM-dd`）的数据，不调用 ClickHouse |

ClickHouse 查询参数通过 MyBatis 绑定。分支行排序字段由 XML 内固定白名单映射；分页、榜单和下钻汇总分别执行独立查询。当前尚未连接目标 ClickHouse 实例，查询结果及执行计划需在目标环境验证。CK 加工未写入的未执行排程无法由宽表查询恢复。

任务数按 `(skill_id, job_id, execute_date, cust_uid)` 精确去重，排除空技能、任务和客户标识；同一逻辑任务日内重跑合并。推荐客户数按非空 `cust_uid` 去重，客户经理人数按有推荐客户记录的非空 `sap_id` 去重。查看、洞察、电访客户数分别按对应 `click_type` 的非空 `click_cust_uid` 去重，点击次数按非空 `click_id` 去重。接触客户按 `click_type` 为 plan/insight/phone 的非空 `contact_cust_uid` 去重。派生率、人均和流失指标由后端复用基础数计算。

历史 TDsql 统计的验证记录见 [SQL验证记录](report-sql-validation.md)，不代表当前 ClickHouse 查询已验证。

## 2. 统一响应与结果判断

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| code | integer | 业务码；200成功 |
| message | string | 可展示的结果说明 |
| success | boolean | 成功true，失败false |
| data | object或null | 成功数据对象；失败为null |

应用可控制的正常与异常 JSON 响应 HTTP 状态均为200；客户端应判断code和success。网关、容器等应用外部错误不保证该结构。

结果判断：`code=200` 表示成功，其他值均表示失败；失败原因查看 `message`，失败时 `data=null`。不应按错误文案编写客户端判断逻辑。

## 3.1 检索选项

**请求**：`POST /api/v1/reports/filters`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |

**请求示例**

```json
{
  "bbkId": "B01",
  "orgId": "O01",
  "skillIds": [
    "S01",
    "S02"
  ]
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.branches` | `array<object>` | 否 | 分行数组 |
| `data.branches[].id` | string | 是 | 编号，按编号识别对象 |
| `data.branches[].name` | string | 是 | 展示名称 |
| `data.branches[].subBranches` | `array<object>` | 否 | 支行候选项数组 |
| `data.branches[].subBranches[].id` | string | 是 | 编号，按编号识别对象 |
| `data.branches[].subBranches[].name` | string | 是 | 展示名称 |
| `data.skills` | `array<object>` | 否 | 技能数组 |
| `data.skills[].id` | string | 是 | 编号，按编号识别对象 |
| `data.skills[].name` | string | 是 | 技能中文名称，取 swe_marketplace_skills.cn_name |
| `data.levels` | `array<string>` | 否 | 客户经理等级字符串数组 |

**成功响应示例**（编号及名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "branches": [
      {
        "id": "B01",
        "name": "示例分行",
        "subBranches": [
          {"id": "O01", "name": "示例支行一"},
          {"id": "O02", "name": "示例支行二"}
        ]
      }
    ],
    "skills": [
      {"id": "S01", "name": "示例技能"}
    ],
    "levels": ["L1", "L2"]
  },
  "success": true
}
```

**返回结构变化**：移除顶层 `data.subBranches`，支行位于 `data.branches[].subBranches`。技能和等级保持独立列表；同一个支行编号出现在不同分行时，前端使用分行编号与支行编号的组合识别机构。无候选项时对应数组返回 `[]`。

**规则**：

| 返回数据 | 来源与条件 |
| --- | --- |
| `branches`及`subBranches` | 人员表全量机构去重，不受bbkId、orgId、skillIds或日期影响；按分行编号分组嵌套支行 |
| `skills`（未选分行、支行） | 技能表source_id=RMASSIST，排除空技能编号，按skill_id去重 |
| `skills`（已选分行或支行） | 规划bbk_id=bbkId、bbk_org_id=orgId（仅应用已传条件）；规划、场景不按删除标记过滤；场景scene_id=技能skill_id；任务plan_id=规划id且skill_ids整字段=scene_id，任务source_id=RMASSIST（不按任务status过滤）；技能source_id=RMASSIST |
| `levels` | 人员表实际pst_lvl，排除NULL和空字符串，去重升序，不受机构/技能条件影响 |

filters使用bbkId和orgId联动技能，两者同时传时取交集，支持仅选分行或仅选支行。skillIds不限制技能候选项；机构树和等级始终全量返回。初次加载传 `{}`，机构变更时传 `{"bbkId":"B01","orgId":"O01"}`。未选机构时可跨全部机构选择任意技能。

人员表不关联目标、规划、场景、任务或执行表。分行按first_bbk_id去重，支行按first_bbk_id和org_id组合去重；排除空分行编号，空支行编号不生成子选项。名称为空不丢弃编号；同分支行组合的名称取非空名称最小值，分行展示取该分行按支行编号排序的首条机构记录名称。各层按编号升序排列。

技能名称取 swe_marketplace_skills 同编号下非空 cn_name 最小值，下拉选项及选中项均展示该名称；id 仍取 skill_id，用于提交筛选条件。不限技能更新时间、删除状态、上下架状态及include_in_statistics，不按规划、场景或其他表的删除标记过滤，也不限制规划发布状态和有效期；不要求有目标人员或执行；已选机构时必须匹配上述任务。机构条件使用规划表所属机构，非目标人员机构；无匹配规划场景或有效任务时skills返回 `[]`，不回退全部技能，不校验分支行归属。

统计接口仍以独立的bbkId、orgId、skillIds、level字段接收实际筛选值。报表 Mapper 的指标查询不再对任何表的 deleted 字段做过滤。

## 3.2 顶部统计指标

实现说明：顶部统计由 ClickHouse 对 `zhituo_skill_detail_all FINAL` 独立聚合，比例和人均指标沿用现有应用层计算规则。机构均值及均值差不再计算。

**请求**：`POST /api/v1/reports/summary`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `level` | string | 否 | 客户经理等级，使用数据库实际值 |
| `skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |
| `startDate` | string(date) | 是 | 排程开始日期，yyyy-MM-dd，含当日 |
| `endDate` | string(date) | 是 | 排程结束日期，yyyy-MM-dd，含当日，不得早于开始日期 |

**请求示例**

```json
{
  "bbkId": "B01",
  "orgId": "O01",
  "level": "L1",
  "skillIds": [
    "S01",
    "S02"
  ],
  "startDate": "2026-11-01",
  "endDate": "2026-11-12"
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.planCount` | integer(int64) | 否 | 规划数，按规划编号去重 |
| `data.skillCount` | integer(int64) | 否 | 技能数，按技能编号去重 |
| `data.taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.recommendedCustomerCount` | integer(int64) | 否 | 推荐客户数，非空custuid在当前范围整体去重 |
| `data.coveredSubBranchCount` | integer(int64) | 否 | 覆盖支行数，按(分行编号,支行编号)去重 |
| `data.averageTaskCount` | integer(int64) | 是 | 人均任务数，四舍五入为整数，无人员为null |
| `data.averageRecommendedCustomerCount` | integer(int64) | 是 | 人均推荐客户数，四舍五入为整数，无人员为null |
| `data.viewRate` | number | 是 | 方案被查看率，百分比数值 |
| `data.contactRate` | number | 是 | 接触率，百分比数值，可能超过100 |

**成功响应示例**（无数据结构示例，编号、名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "planCount": 0,
    "skillCount": 0,
    "taskCount": 0,
    "recommendedCustomerCount": 0,
    "coveredSubBranchCount": 0,
    "averageTaskCount": null,
    "averageRecommendedCustomerCount": null,
    "viewRate": null,
    "contactRate": null
  },
  "success": true
}
```

**规则**：所有指标按所选日期区间整体去重。机构基准保留日期及分行条件，取消支行、等级和技能条件；未选分行时为全行。

## 3.5 执行链路概览

**请求**：`POST /api/v1/reports/execution-overview`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `level` | string | 否 | 客户经理等级，使用数据库实际值 |
| `skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |
| `startDate` | string(date) | 是 | 排程开始日期，yyyy-MM-dd，含当日 |
| `endDate` | string(date) | 是 | 排程结束日期，yyyy-MM-dd，含当日，不得早于开始日期 |

**请求示例**

```json
{
  "bbkId": "B01",
  "orgId": "O01",
  "level": "L1",
  "skillIds": [
    "S01",
    "S02"
  ],
  "startDate": "2026-11-01",
  "endDate": "2026-11-12"
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.recommendedCustomerCount` | integer(int64) | 否 | 推荐客户数，非空custuid在当前范围整体去重 |
| `data.viewCustomerCount` | integer(int64) | 否 | 方案被查看客户数 |
| `data.viewClickCount` | integer(int64) | 否 | 方案查看点击次数，按非空 `click_id` 精确去重，click_type=plan |
| `data.insightCustomerCount` | integer(int64) | 否 | 点击洞察按钮的推荐客户数，button_type=insight |
| `data.insightClickCount` | integer(int64) | 否 | 去洞察点击次数，按非空 `click_id` 精确去重，click_type=insight |
| `data.callCustomerCount` | integer(int64) | 否 | 点击电访按钮的推荐客户数，button_type=phone |
| `data.callClickCount` | integer(int64) | 否 | 去电访点击次数，按非空 `click_id` 精确去重，click_type=phone |
| `data.contactCustomerCount` | integer(int64) | 否 | 接触客户数，沿用顶部接触口径 |
| `data.viewRate` | number | 是 | 方案被查看率，百分比数值 |
| `data.insightRate` | number | 是 | 洞察率，百分比数值 |
| `data.callRate` | number | 是 | 电访率，百分比数值 |
| `data.contactRate` | number | 是 | 接触率，百分比数值，可能超过100 |
| `data.actionCustomerCount` | integer(int64) | 否 | 当前筛选范围内查看/洞察/电访的非空 click_cust_uid 并集精确去重数；不累加三类计数；无数据为0 |
| `data.actionContactRate` | number | 是 | 接触客户数 ÷ actionCustomerCount × 100，HALF_UP保留2位；并集数为0时null；仅用于链路汇合至接触，原contactRate仍以推荐数为分母 |
| `data.managerCount` | integer(int64) | 否 | 执行客户经理人数，按工号去重 |
| `data.customersPerTask` | number | 是 | 推荐客户数÷任务数，保留1位小数；任务数为0时null |
| `data.averageTaskCount` | integer(int64) | 是 | 人均任务数，四舍五入为整数，无人员为null |
| `data.averageRecommendedCustomerCount` | integer(int64) | 是 | 人均推荐客户数，四舍五入为整数，无人员为null |
| `data.averageContactCustomerCount` | integer(int64) | 是 | 人均接触客户数，四舍五入为整数，无人员为null |
| `data.largestLoss` | object | 是 | 三个汇总环节中最大流失率对应环节；全部分母为0时null |
| `data.largestLoss.fromStage` | string | 是 | 来源阶段，task（任务下发）/recommended（名单推荐）/action（三类行为客户并集） |
| `data.largestLoss.toStage` | string | 是 | 目标阶段，recommended/action/contact |
| `data.largestLoss.customerDifference` | integer(int64) | 否 | 来源客户数－目标客户数，允许负值 |
| `data.largestLoss.lossRate` | number | 是 | 分支流失率，百分比数值，允许负值 |

**成功响应示例**（无数据结构示例，编号、名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "taskCount": 0,
    "recommendedCustomerCount": 0,
    "viewCustomerCount": 0,
    "viewClickCount": 0,
    "insightCustomerCount": 0,
    "insightClickCount": 0,
    "callCustomerCount": 0,
    "callClickCount": 0,
    "contactCustomerCount": 0,
    "viewRate": null,
    "insightRate": null,
    "callRate": null,
    "contactRate": null,
    "managerCount": 0,
    "customersPerTask": null,
    "averageTaskCount": null,
    "averageRecommendedCustomerCount": null,
    "averageContactCustomerCount": null,
    "actionCustomerCount": 0,
    "actionContactRate": null,
    "largestLoss": null
  },
  "success": true
}
```

**规则**：任务→推荐之后，查看、洞察、电访是三条并行分支，再合至接触。查看/洞察/电访的行为率分别为该行为客户数÷推荐客户数；对应流失率为（推荐数－该行为数）÷推荐数。actionCustomerCount 在与其他指标完全相同的日期、机构、等级、技能范围，对 click_type IN (plan, insight, phone) 的非空 click_cust_uid 取并集精确去重。并集→接触的流失量为 actionCustomerCount－contactCustomerCount，流失率为流失量÷actionCustomerCount。largestLoss 仅按任务下发→名单推荐、名单推荐→三类行为客户去重并集、行为并集→接触的顺序比较未舍入比率；每段流失率均为（来源数量－目标数量）÷来源数量，不将单类行为率纳入最大流失比较，零分母不参与，全部不可计算时null；并列取第一条边，允许负值。响应率值均为百分比数值。原contactRate继续表示接触数÷推荐数，避免影响其他区域既有口径。新增字段均随data返回，非空去重数无数据为0；请求、校验及错误码不变。

例如推荐100户，查看60户、洞察50户、电访40户，三类并集80户，接触60户：三条分支流失率分别40%、50%、60%；并集至接触流失20户、25%，若任务下发100个，则三个汇总环节流失率依次为0%、20%、25%，最大流失为action→contact（20户、25%）；不能用60＋50＋40作为接触分母。

## 3.6 支行执行明细

**请求**：`POST /api/v1/reports/execution-branches`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `filters` | object | 是 | 顶部检索条件，嵌套日期必填 |
| `filters.bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `filters.orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `filters.level` | string | 否 | 客户经理等级，使用数据库实际值 |
| `filters.skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |
| `filters.startDate` | string(date) | 是 | 排程开始日期，yyyy-MM-dd，含当日 |
| `filters.endDate` | string(date) | 是 | 排程结束日期，yyyy-MM-dd，含当日，不得早于开始日期 |
| `sortKey` | string | 否 | 排序字段，省略、null或空字符串默认viewRate；支持skillCount、taskCount、recommendedCustomerCount、viewRate、insightRate、callRate、contactRate |
| `sortDir` | string | 否 | 排序方向asc/desc，省略、null或空字符串默认desc |
| `pageNo` | integer | 否 | 从1开始；省略或null默认1，小于1返回参数校验错误 |
| `pageSize` | integer | 否 | 1至200；省略或null默认20，越界返回参数校验错误 |
| `includeRankings` | boolean | 否 | 默认false；true时从同一支行聚合结果同时返回查看率高低榜；false时不计算排行榜 |

**请求示例**

```json
{
  "filters": {
    "bbkId": "B01",
    "orgId": "O01",
    "level": "L1",
    "skillIds": [
      "S01"
    ],
    "startDate": "2026-11-01",
    "endDate": "2026-11-12"
  },
  "sortKey": "viewRate",
  "sortDir": "desc",
  "pageNo": 1,
  "pageSize": 20,
  "includeRankings": true
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.total` | integer(int64) | 否 | 完整筛选范围内支行总条数，按分行+支行组合去重 |
| `data.pageNo` | integer | 否 | 本次请求页码 |
| `data.pageSize` | integer | 否 | 本次每页条数 |
| `data.rows` | `array<object>` | 否 | 明细数组；无数据为空数组 |
| `data.topRows` | `array<object>` | 否 | 当前完整筛选范围的查看率最高10家，元素字段同rows；includeRankings=false时为[] |
| `data.bottomRows` | `array<object>` | 否 | 当前完整筛选范围的查看率最低10家，元素字段同rows；includeRankings=false时为[] |
| `data.rows[].bbkId` | string | 是 | 分行编号 |
| `data.rows[].bbkName` | string | 是 | 分行名称 |
| `data.rows[].orgId` | string | 是 | 支行编号；规划分行下钻可为null |
| `data.rows[].orgName` | string | 是 | 支行名称 |
| `data.rows[].skillCount` | integer(int64) | 否 | 技能数，按技能编号去重 |
| `data.rows[].taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.rows[].recommendedCustomerCount` | integer(int64) | 否 | 推荐客户数，非空custuid在当前范围整体去重 |
| `data.rows[].viewCustomerCount` | integer(int64) | 否 | 方案被查看客户数 |
| `data.rows[].viewClickCount` | integer(int64) | 否 | 方案查看点击次数，按非空click_id精确去重，click_type=plan |
| `data.rows[].insightCustomerCount` | integer(int64) | 否 | 点击洞察按钮的推荐客户数，button_type=insight |
| `data.rows[].insightClickCount` | integer(int64) | 否 | 去洞察点击次数，按非空click_id精确去重，click_type=insight |
| `data.rows[].callCustomerCount` | integer(int64) | 否 | 点击电访按钮的推荐客户数，button_type=phone |
| `data.rows[].callClickCount` | integer(int64) | 否 | 去电访点击次数，按非空click_id精确去重，click_type=phone |
| `data.rows[].contactCustomerCount` | integer(int64) | 否 | 接触客户数，沿用顶部接触口径 |
| `data.rows[].viewRate` | number | 是 | 方案被查看率，百分比数值 |
| `data.rows[].insightRate` | number | 是 | 洞察率，百分比数值 |
| `data.rows[].callRate` | number | 是 | 电访率，百分比数值 |
| `data.rows[].contactRate` | number | 是 | 接触率，百分比数值，可能超过100 |

**成功响应示例**（无数据结构示例，编号、名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "total": 0,
    "pageNo": 1,
    "pageSize": 20,
    "rows": [],
    "topRows": [],
    "bottomRows": []
  },
  "success": true
}
```

**规则**：先在数据库按完整筛选聚合支行计数，再数据库排序并LIMIT/OFFSET分页，不在Java内全量排序或截页。七个约定字段支持升降序，默认查看率倒序。null比率在两种方向中均排最后；查看率同值时先按推荐客户数倒序，再按分行编号、支行编号升序，与排行榜保持一致；其他排序字段同值时按分行编号、支行编号升序。机构均值、差值和颜色状态不再返回。


分页总数、当前页与可选高低榜从同一条SQL的支行聚合CTE读取；计数通过META行返回，空结果或请求页越界仍返回total，不触发补总数查询，不自动改写请求页码。数量及率值口径不变；率按高精度DECIMAL商排序，展示百分比仍由后端计算并保留两位。前端筛选、排序、刷新或每页条数改变均回第一页；Excel导出仅调用execution-export批量取数，不调用支行分页及下钻接口。

## 3.7 客户经理执行明细

**请求**：`POST /api/v1/reports/execution-branches/managers`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `filters` | object | 是 | 顶部检索条件，嵌套日期必填 |
| `filters.bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `filters.orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `filters.level` | string | 否 | 客户经理等级，使用数据库实际值 |
| `filters.skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |
| `filters.startDate` | string(date) | 是 | 排程开始日期，yyyy-MM-dd，含当日 |
| `filters.endDate` | string(date) | 是 | 排程结束日期，yyyy-MM-dd，含当日，不得早于开始日期 |
| `scopeBbkId` | string | 是 | 点击机构的分行编号，须在顶部机构范围内 |
| `scopeOrgId` | string | 是 | 点击机构的支行编号，须在顶部范围内 |

**请求示例**

```json
{
  "filters": {
    "bbkId": "B01",
    "orgId": "O01",
    "level": "L1",
    "skillIds": [
      "S01"
    ],
    "startDate": "2026-11-01",
    "endDate": "2026-11-12"
  },
  "scopeBbkId": "B01",
  "scopeOrgId": "O01"
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.bbkId` | string | 是 | 分行编号 |
| `data.bbkName` | string | 是 | 分行名称 |
| `data.orgId` | string | 是 | 支行编号；规划分行下钻可为null |
| `data.orgName` | string | 是 | 支行名称 |
| `data.summary` | object | 否 | 当前点击支行整体重新去重的汇总 |
| `data.summary.managerCount` | integer(int64) | 否 | 执行客户经理人数，按工号去重 |
| `data.summary.taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.summary.recommendedCustomerCount` | integer(int64) | 否 | 推荐客户数，非空custuid在当前范围整体去重 |
| `data.summary.contactRate` | number | 是 | 接触率，百分比数值，可能超过100 |
| `data.rows` | `array<object>` | 否 | 明细数组；无数据为空数组 |
| `data.rows[].sapId` | string | 是 | 客户经理工号 |
| `data.rows[].userName` | string | 是 | 客户经理姓名 |
| `data.rows[].level` | string | 是 | 客户经理等级，使用数据库实际值 |
| `data.rows[].skills` | `array<object>` | 否 | 技能数组 |
| `data.rows[].skills[].skillId` | string | 是 | 技能编号 |
| `data.rows[].skills[].skillName` | string | 是 | 技能名称 |
| `data.rows[].taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.rows[].recommendedCustomerCount` | integer(int64) | 否 | 推荐客户数，非空custuid在当前范围整体去重 |
| `data.rows[].viewCustomerCount` | integer(int64) | 否 | 当前客户经理范围内，子方案预览或plan按钮点击对应customer_id并集去重 |
| `data.rows[].viewClickCount` | integer(int64) | 否 | 方案查看点击次数，按非空click_id精确去重，click_type=plan |
| `data.rows[].insightCustomerCount` | integer(int64) | 否 | 当前客户经理范围内，button_type=insight点击对应客户去重 |
| `data.rows[].insightClickCount` | integer(int64) | 否 | 去洞察点击次数，按非空click_id精确去重，click_type=insight |
| `data.rows[].callCustomerCount` | integer(int64) | 否 | 当前客户经理范围内，button_type=phone点击对应客户去重 |
| `data.rows[].callClickCount` | integer(int64) | 否 | 去电访点击次数，按非空click_id精确去重，click_type=phone |
| `data.rows[].contactCustomerCount` | integer(int64) | 否 | 当前客户经理范围内，按关联接触明细cust_uid去重，沿用支行接触口径 |
| `data.rows[].viewRate` | number | 是 | 方案被查看客户数÷推荐客户数×100，分母为0时为null |
| `data.rows[].insightRate` | number | 是 | 去洞察客户数÷推荐客户数×100，分母为0时为null |
| `data.rows[].callRate` | number | 是 | 去电访客户数÷推荐客户数×100，分母为0时为null |
| `data.rows[].contactRate` | number | 是 | 接触客户数÷推荐客户数×100，分母为0时为null，可能超过100 |

**成功响应示例**（无数据结构示例，编号、名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "bbkId": "B01",
    "bbkName": "示例分行",
    "orgId": "O01",
    "orgName": "示例支行",
    "summary": {
      "managerCount": 0,
      "taskCount": 0,
      "recommendedCustomerCount": 0,
      "contactRate": null
    },
    "rows": []
  },
  "success": true
}
```

**规则**：继承filters并限定点击支行，按任务数倒序、工号升序。各行计数和率值按单个客户经理粒度聚合，客户跨人员可能重复；summary重新按支行整体去重，不能求和rows得到汇总。skills仅展示筛选范围内实际参与执行的技能。无数据时返回空rows；机构记录存在时返回机构名称，不存在时名称为null。

## 3.8 技能执行明细

**请求**：`POST /api/v1/reports/execution-branches/skills`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `filters` | object | 是 | 顶部检索条件，嵌套日期必填 |
| `filters.bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `filters.orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `filters.level` | string | 否 | 客户经理等级，使用数据库实际值 |
| `filters.skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |
| `filters.startDate` | string(date) | 是 | 排程开始日期，yyyy-MM-dd，含当日 |
| `filters.endDate` | string(date) | 是 | 排程结束日期，yyyy-MM-dd，含当日，不得早于开始日期 |
| `scopeBbkId` | string | 是 | 点击机构的分行编号，须在顶部机构范围内 |
| `scopeOrgId` | string | 是 | 点击机构的支行编号，须在顶部范围内 |

**请求示例**

```json
{
  "filters": {
    "bbkId": "B01",
    "orgId": "O01",
    "level": "L1",
    "skillIds": [
      "S01"
    ],
    "startDate": "2026-11-01",
    "endDate": "2026-11-12"
  },
  "scopeBbkId": "B01",
  "scopeOrgId": "O01"
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.bbkId` | string | 是 | 分行编号 |
| `data.bbkName` | string | 是 | 分行名称 |
| `data.orgId` | string | 是 | 支行编号；规划分行下钻可为null |
| `data.orgName` | string | 是 | 支行名称 |
| `data.summary` | object | 否 | 当前点击支行整体重新去重的汇总 |
| `data.summary.skillCount` | integer(int64) | 否 | 技能数，按技能编号去重 |
| `data.summary.managerCount` | integer(int64) | 否 | 执行客户经理人数，按工号去重 |
| `data.summary.taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.summary.planCount` | integer(int64) | 否 | 规划数，按规划编号去重 |
| `data.rows` | `array<object>` | 否 | 明细数组；无数据为空数组 |
| `data.rows[].skillId` | string | 是 | 技能编号 |
| `data.rows[].skillName` | string | 是 | 技能名称 |
| `data.rows[].managerCount` | integer(int64) | 否 | 执行客户经理人数，按工号去重 |
| `data.rows[].taskCount` | integer(int64) | 否 | 任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.rows[].recommendedCustomerCount` | integer(int64) | 否 | 推荐客户数，非空custuid在当前范围整体去重 |
| `data.rows[].viewCustomerCount` | integer(int64) | 否 | 当前技能范围内，子方案预览或plan按钮点击对应customer_id并集去重 |
| `data.rows[].viewClickCount` | integer(int64) | 否 | 方案查看点击次数，按非空click_id精确去重，click_type=plan |
| `data.rows[].insightCustomerCount` | integer(int64) | 否 | 当前技能范围内，button_type=insight点击对应客户去重 |
| `data.rows[].insightClickCount` | integer(int64) | 否 | 去洞察点击次数，按非空click_id精确去重，click_type=insight |
| `data.rows[].callCustomerCount` | integer(int64) | 否 | 当前技能范围内，button_type=phone点击对应客户去重 |
| `data.rows[].callClickCount` | integer(int64) | 否 | 去电访点击次数，按非空click_id精确去重，click_type=phone |
| `data.rows[].contactCustomerCount` | integer(int64) | 否 | 当前技能范围内，按关联接触明细cust_uid去重，沿用支行接触口径 |
| `data.rows[].viewRate` | number | 是 | 方案被查看客户数÷推荐客户数×100，分母为0时为null |
| `data.rows[].insightRate` | number | 是 | 去洞察客户数÷推荐客户数×100，分母为0时为null |
| `data.rows[].callRate` | number | 是 | 去电访客户数÷推荐客户数×100，分母为0时为null |
| `data.rows[].contactRate` | number | 是 | 接触客户数÷推荐客户数×100，分母为0时为null，可能超过100 |
| `data.rows[].planCount` | integer(int64) | 否 | 规划数，按规划编号去重 |

**成功响应示例**（无数据结构示例，编号、名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "bbkId": "B01",
    "bbkName": "示例分行",
    "orgId": "O01",
    "orgName": "示例支行",
    "summary": {
      "skillCount": 0,
      "managerCount": 0,
      "taskCount": 0,
      "planCount": 0
    },
    "rows": []
  },
  "success": true
}
```

**规则**：继承filters并限定点击支行，按任务数倒序、技能编号升序。技能类型不展示、不返回。各行按单项技能粒度聚合，同一客户经理或客户可能参与多个技能，因此不能累加技能行作为支行汇总；summary在支行整体去重。无数据时返回空rows；机构记录存在时返回机构名称，不存在时名称为null。

## 3.9 执行走势

**请求**：`POST /api/v1/reports/execution-trend`

**请求字段**

“必填”包括字段校验和业务校验；使用点号表示嵌套字段，`[]` 表示数组元素。

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `bbkId` | string | 否 | 分行编号；请求未传、null或空字符串表示全部 |
| `orgId` | string | 否 | 支行编号；请求未传、null或空字符串表示全部 |
| `level` | string | 否 | 客户经理等级，使用数据库实际值 |
| `skillIds` | `array<string>` | 否 | 技能编号数组，支持多选；未传、null或空数组表示全部，按所选技能合并后统一去重统计 |
| `startDate` | string(date) | 是 | 排程开始日期，yyyy-MM-dd，含当日 |
| `endDate` | string(date) | 是 | 排程结束日期，yyyy-MM-dd，含当日，不得早于开始日期 |

**请求示例**

```json
{
  "bbkId": "B01",
  "orgId": "O01",
  "level": "L1",
  "skillIds": [
    "S01",
    "S02"
  ],
  "startDate": "2026-11-01",
  "endDate": "2026-11-01"
}
```

**响应字段**

响应表的“可空”描述字段值；嵌套字段仅在父对象非null或数组存在元素时适用。

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| `code` | integer | 否 | 业务码，成功为200 |
| `message` | string | 否 | 结果说明 |
| `success` | boolean | 否 | 成功为true |
| `data` | object | 是 | 成功时为下列业务对象，失败时为null |
| `data.dailyPoints` | `array<object>` | 否 | 按日期升序排列，完整覆盖所选区间；无数据日期仍返回一项 |
| `data.dailyPoints[].date` | string(date) | 否 | 排程日期，yyyy-MM-dd |
| `data.dailyPoints[].taskCount` | integer(int64) | 否 | 当日任务数；排除空技能、任务及客户标识，按(skill_id,job_id,execute_date,cust_uid)精确去重，同一逻辑任务日内重跑合并 |
| `data.dailyPoints[].recommendedCustomerCount` | integer(int64) | 否 | 当日推荐客户数，非空custuid去重 |
| `data.dailyPoints[].viewCustomerCount` | integer(int64) | 否 | 当日方案被查看客户数，子方案预览或plan按钮点击对应customer_id去重 |
| `data.dailyPoints[].viewClickCount` | integer(int64) | 否 | 当日方案查看点击次数，按非空 `click_id` 精确去重，click_type=plan |
| `data.dailyPoints[].insightCustomerCount` | integer(int64) | 否 | 当日洞察点击客户数，button_click且button_type=insight |
| `data.dailyPoints[].insightClickCount` | integer(int64) | 否 | 当日去洞察点击次数，按非空 `click_id` 精确去重，click_type=insight |
| `data.dailyPoints[].callCustomerCount` | integer(int64) | 否 | 当日电访点击客户数，button_click且button_type=phone |
| `data.dailyPoints[].callClickCount` | integer(int64) | 否 | 当日去电访点击次数，按非空 `click_id` 精确去重，click_type=phone |
| `data.dailyPoints[].contactCustomerCount` | integer(int64) | 否 | 当日接触客户数，关联接触明细cust_uid去重，NULL不计、空字符串计一个值 |
| `data.dailyPoints[].viewRate` | number | 是 | 当日方案被查看率；查看客户数÷推荐客户数×100，分母为0时为null |
| `data.dailyPoints[].insightRate` | number | 是 | 当日洞察率；洞察客户数÷推荐客户数×100，分母为0时为null |
| `data.dailyPoints[].callRate` | number | 是 | 当日电访率；电访客户数÷推荐客户数×100，分母为0时为null |
| `data.dailyPoints[].contactRate` | number | 是 | 当日接触率；接触客户数÷推荐客户数×100，分母为0时为null，可超过100 |

**成功响应示例**（示意数据，编号及名称为占位值）：

```json
{
  "code": 200,
  "message": "成功",
  "data": {
    "dailyPoints": [
      {
        "date": "2026-11-01",
        "taskCount": 10,
        "recommendedCustomerCount": 10,
        "viewCustomerCount": 8,
        "viewClickCount": 12,
        "insightCustomerCount": 6,
        "insightClickCount": 9,
        "callCustomerCount": 4,
        "callClickCount": 5,
        "contactCustomerCount": 2,
        "viewRate": 80,
        "insightRate": 60,
        "callRate": 40,
        "contactRate": 20
      }
    ]
  },
  "success": true
}
```

**规则**

- 按所选startDate至endDate逐日统计，包含首尾；不固定近7天。单日返回一个数据点，连续12日返回12个数据点。
- 沿用执行链路的数据关联与每天最新执行规则，洞察和电访点击须匹配推荐客户及执行当天；不要求先查看或先洞察，不代表接通。
- 同一客户关联多条任务，至少一次符合条件的查看即计入当日查看客户；四项率均以当天推荐客户数为分母，展示值四舍五入保留两位小数。
- 每日独立去重；区间累计需在整个区间重新去重，不能相加每日客户数或平均每日率替代累计指标。
- 无数据日期数量为0、四项率为null；接触率不截断至100%。
- 日期缺失、格式错误或倒置返回10000；机构无匹配数据正常返回逐日零值与null率。

## 4. 执行分析接口错误与验证说明

三个执行分析接口沿用第2节统一响应。参数校验失败HTTP为200、code为10000、success为false、data为null；未预期异常使用99999。message说明具体原因，客户端不按文案判断错误类型。不新增鉴权要求或错误码。

**参数错误响应示例**（开始日期晚于结束日期）：

```json
{
  "code": 10000,
  "message": "开始日期不能晚于结束日期",
  "data": null,
  "success": false
}
```

执行分析接口实际响应及数据库独立计算核对见 [执行分析接口验证记录](report-execution-analysis-validation.md)，153项通过；示例不作为运行测试结果。本次不进行原HTML接口联调。

## 5. 调用示例

```bash
curl -X POST 'http://localhost:8080/api/v1/reports/execution-branches/skills' \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json' \
  -d '{"filters":{"startDate":"2026-11-01","endDate":"2026-11-12","bbkId":"B01"},"scopeBbkId":"B01","scopeOrgId":"O01"}'
```

上例地址与机构编号需替换为目标环境实际值。技能明细有数据时，行示例如下（此处仅为data.rows中的一行）：

```json
{
  "skillId": "S01",
  "skillName": "示例技能",
  "managerCount": 2,
  "taskCount": 10,
  "recommendedCustomerCount": 8,
  "viewRate": 75.0,
  "contactRate": 50.0,
  "planCount": 1
}
```

## 当前查询与榜单

`/execution-branches` 在 `includeRankings=true` 时一并返回 `topRows` 和 `bottomRows`。PlanReportNext 的需关注支行使用 `bottomRows`，保留完整日期、分行、支行、等级和技能筛选；普通翻页及排序可传 `includeRankings=false`。支行明细、总数和榜单由 ClickHouse 分别查询。不再提供独立榜单接口。

## 执行视角批量导出

POST /api/v1/reports/execution-export。成功为HTTP 200、code=200、success=true；失败沿用统一错误码，参数错误为10000。请求复用ReportSummaryRequest，日期必填，日期倒置、非法日期、多个技能等校验与execution-overview相同；不接收pageNo/pageSize或下钻scope参数。

请求示例：
```json
{"startDate":"2026-12-01","endDate":"2026-12-22","bbkId":"D1","skillIds":[]}
```

| 请求字段 | 类型 | 必填/可空 | 说明 |
| --- | --- | --- | --- |
| startDate/endDate | string(date) | 必填，不可空 | 闭区间执行日期 |
| bbkId/orgId/level | string | 可选，可空 | 分行、支行、等级；空字符串视为未传 |
| skillIds | string[] | 可选，可空 | 零或多个技能编号 |

响应data包含四个非空数组，无数据为[]，任一聚合查询失败不返回部分结果。固定执行四次CK聚合，均查询zhituo_skill_detail_all FINAL并套用相同过滤；不会按支行数量增加查询。四个粒度分别为分行+支行、分行+支行+技能、分行+支行+工号、分行+支行+工号+技能；各粒度独立精确去重，不能用细粒度累加替代汇总。

| 响应数组 | 行字段及类型 |
| --- | --- |
| data.branches | 与3.6的rows一致 |
| data.skills | 与3.8的rows一致，增加可空string bbkId/bbkName/orgId/orgName |
| data.managers | 与3.7的rows一致，增加可空string bbkId/bbkName/orgId/orgName；skills为当前经理所在支行的技能列表 |
| data.managerSkills | 可空string bbkId/bbkName/orgId/orgName/sapId/userName/level/skillId/skillName；非空int64 taskCount/recommendedCustomerCount/viewCustomerCount/viewClickCount/insightCustomerCount/insightClickCount/callCustomerCount/callClickCount/contactCustomerCount；可空number viewRate/insightRate/callRate/contactRate |

上述数量无数据为0；率为行为客户数÷推荐客户数×100，保留两位，分母为0返回null。客户经理技能行使用经理与技能组合的独立计数，不复制经理汇总。行为字段使用CK click_type=plan/insight/phone，接触使用contact_cust_uid。新增机构字段也随原经理/技能下钻rows返回，原字段含义不变。

成功响应示例：
```json
{"code":200,"message":"成功","success":true,"data":{"branches":[],"skills":[],"managers":[],"managerSkills":[]}}
```

前端仅一次请求获取上述数据并生成四个sheet；不再使用分页批大小200，不受表格当前页影响。目标CK的执行计划、内存和大范围耗时尚需部署环境验证。


## 真实接触链路追踪

新增 `POST /api/v1/reports/contact-trace`，独立使用接触日期、分行、支行、客户经理级别筛选；可选 insuranceSkillIds、customerUpgradeSkillIds 分别限定在对应技能组配置内，两组独立筛选，缺省或空数组使用本组全部配置，仅影响本组技能证据。完整契约、错误和示例见 [接触链路接口](report-contact-trace-api.md)。

接触链路另提供 `POST /api/v1/reports/contact-trace/scopes`，独立读取两组配置范围，无请求参数、不访问业务明细；完整字段和示例见 [接触链路接口](report-contact-trace-api.md#独立加载领域专家范围)。
