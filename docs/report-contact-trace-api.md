# 真实接触链路追踪

## 接口与日期

`POST /api/v1/reports/contact-trace`。前端沿用 `/zhituo/api/v1/` 代理前缀和统一响应信封。

请求独立于其他报表指标。链路卡片技能筛选分别通过 `insuranceSkillIds`、`customerUpgradeSkillIds` 传编号，前端复用页面技能选项的 `{ id, name }` 显示名称并按名称搜索；每组候选仅保留本组配置范围内且能映射名称的技能。缺失名称时提示“技能名称未同步”，默认范围按配置 ID 生效，不因缺失名称而改变。顶部技能筛选保持独立。

| 参数 | 类型 | 必填/可空 | 说明 |
| --- | --- | --- | --- |
| startDate | string，yyyy-MM-dd | 必填，不可空 | 接触开始日期 |
| endDate | string，yyyy-MM-dd | 必填，不可空 | 接触结束日期，含首尾，共1至366天 |
| bbkId | string | 可选，可空 | 接触表 frs_bbk_org_id；空串等同未选 |
| orgId | string | 可选，可空 | 接触表 brn_org_id，网点口径；空串等同未选 |
| level | string | 可选，可空 | 接触表 pst_lvl；空串等同未选 |
| insuranceSkillIds | string[] | 可选，可空 | 缺省或null使用保险组配置的第一个技能 ID（按配置顺序）；显式空数组使用本组全部配置；非空须为保险领域专家有效配置的子集，元素不可为 null 或空串 |
| customerUpgradeSkillIds | string[] | 可选，可空 | 缺省、null 或空数组使用客群提升组全部配置；非空须为客群提升领域专家有效配置的子集，元素不可为 null 或空串 |

```json
{"startDate":"2026-12-24","endDate":"2026-12-24","bbkId":"branch-example","orgId":"outlet-example","level":"L1","insuranceSkillIds":["example-insurance"],"customerUpgradeSkillIds":[]}
```

分行、支行、级别均以接触事实为筛选依据；技能证据只按接触中的客户、经理及相应日期匹配，不重复依赖技能表上的历史机构和等级字段。分行与支行不匹配时自然返回无接触。

## 数据口径

主表为接触明细 `claw_cust_cont_cmt_mrk_all`；使用 `cont_dt`，不使用数据入库日 `dw_dat_dt` 替代接触日期。分类1为保险，对应保险领域专家；分类2为客群提升，对应客群提升领域专家。

技能明细沿用当前查询入口 `zhituo_skill_detail_all`，用户已确认底层技能表重建为按 execute_date 分区。两表不 JOIN，也不使用跨表子查询。

每天最多执行三次查询：一次真实接触聚合、一次两组技能合并的推荐覆盖聚合、一次两组技能合并的点击聚合。当日无可匹配接触或相关组尚未配置时不查询技能证据。不再每500条接触重查技能。

推荐查询直接使用 execute_date = 接触日，以利用执行日期分区；点击查询只使用点击日条件，不能添加执行日限制，因此跨执行日点击仍可能访问多个执行分区。两类证据均按当天有效接触涉及的客户经理和已配置技能范围限制，数据库先按分类/经理/客户聚合；一个技能属于两组时，将证据分别映射到两组。客户是否实际发生对应分类接触，再由内存索引匹配。

接触与证据都按天读取，处理完成后释放当日明细，只保留周期去重集合。接触 SQL 使用剩余处理额度+1作为 LIMIT；推荐、点击 SQL 各使用400001作为 LIMIT，超过400000条当日分类/经理/客户证据时整体报错，不使用截断结果统计。LIMIT 约束返回行数，不代表数据库扫描行数上限；分区命中及实际耗时需使用真实 CK 执行计划核验。

| 结果 | 条件 |
| --- | --- |
| 通过专家领域接触 | 接触 cust_uid = click_cust_uid，cm_id = sap_id；点击日期=接触日期，cont_start_tm 严格大于 click_time；不限制 execute_date |
| 推荐名单已覆盖，未通过领域专家接触 | 接触 cust_uid = 推荐 cust_uid，cm_id = sap_id，execute_date = cont_dt；不属于通过专家领域接触 |
| 推荐名单未覆盖 | 同日同经理同技能组未命中推荐客户，且不属于通过专家领域接触 |

全部数量按整个接触周期的 cust_uid 去重。每分类内优先点击，其次覆盖，再次推荐名单未覆盖；三项之和等于对应分类接触客户数。同客户可重复出现在两个备注分类，因此分类之和可能超过总量。其他/空分类计入总量，并单独提示其客户数，不强制分配到两个业务分类。

接触明细在应用日期、分行、支行、级别条件后，先按 `(cust_uid, brn_org_id, cm_id, cont_start_tm, cmt_ctg)` 五字段组合进行业务去重。不同网点、经理、接触开始时间或备注分类的记录不会在该步骤合并；去重完成后，每日同客户/经理/分类保留最晚接触、技能组保留最早有效点击，判断是否存在一次通过专家领域接触；此压缩不改变存在性判断。无效点击时间不参与点击匹配，不影响推荐覆盖。

来源替换表先 FINAL 再聚合；不同数据分区内重复出现的同客户接触不累加。若跨分区更新会改变客户经理或分类，需确认上游快照/纠错机制；当前按查询可见事实统计。

点击时间按 Asia/Shanghai 解析并取日，部署的接触 DateTime、ClickHouse/JDBC 会话必须使用一致业务时区。

## 响应

外层固定为 `{"code":200,"success":true,"message":"成功","data":{...}}`。

| data 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| totalCustomerCount | integer(int64) | 否 | 所选范围全部接触客户去重 |
| unclassifiedCustomerCount | integer(int64) | 否 | 存在其他/空分类接触的客户去重，可与两个已知分类重叠 |
| categories | array | 否 | 固定按1、2顺序返回两项 |

| 分类字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| category | string | 否 | 1或2 |
| categoryName | string | 否 | 保险或客群提升 |
| groupName | string | 否 | 保险领域专家或客群提升领域专家 |
| contactCustomerCount | integer(int64) | 否 | 本分类接触客户数 |
| configured | boolean | 否 | 技能组是否已配置真实编号 |
| skillIds | string[] | 否 | 去重后的全量组内配置编号，不随本次筛选缩小 |
| clickedCustomerCount | integer(int64) | 是 | 通过专家领域接触客户数 |
| coveredWithoutClickCustomerCount | integer(int64) | 是 | 推荐名单已覆盖、未通过领域专家接触客户数 |
| uncoveredCustomerCount | integer(int64) | 是 | 推荐名单未覆盖客户数 |

已配置时三个分类数均非空，无数据为0。未配置时三项为 null，不能将缺失证据误报为全部推荐名单未覆盖。占比由前端以分类接触客户数为分母计算，分母为0显示“—”。

以下为明确标注的结构示例，不代表真实业务数据：

```json
{"code":200,"success":true,"message":"成功","data":{"totalCustomerCount":1200,"unclassifiedCustomerCount":0,"categories":[{"category":"1","categoryName":"保险","groupName":"保险领域专家","contactCustomerCount":800,"configured":true,"skillIds":["example-insurance"],"clickedCustomerCount":320,"coveredWithoutClickCustomerCount":280,"uncoveredCustomerCount":200},{"category":"2","categoryName":"客群提升","groupName":"客群提升领域专家","contactCustomerCount":500,"configured":false,"skillIds":["xxx"],"clickedCustomerCount":null,"coveredWithoutClickCustomerCount":null,"uncoveredCustomerCount":null}]}}
```

## 校验与错误

HTTP 状态与项目一致，应用错误仍为200，用信封 code/success 区分。

| code | success | 场景 | data |
| --- | --- | --- | --- |
| 10000 | false | 缺日期、日期格式错误、开始晚于结束、超过366天、所选技能不在有效配置范围（含 null 或空串元素） | null |
| 10001 | false | 单次超过200000条接触聚合记录，或当日推荐/点击任一种证据超过400000条分类/经理/客户聚合记录，要求缩小筛选范围 | null |
| 99999 | false | 查询、数据源或其他未预期错误，沿用全局异常处理 | null |

任一天或任一类查询失败整体失败，不返回部分统计；前端独立显示错误和重新加载入口。示例：`{"code":10001,"success":false,"message":"接触数据量较大，请缩小日期或机构范围后重试","data":null}`。

## 技能占位与部署

`application.yml` 中两组读取对应配置，支持环境变量覆盖，英文逗号分隔、去空白和去重；空配置或仍含 `xxx` 时跳过该组证据查询并返回 configured=false。

- `CONTACT_TRACE_INSURANCE_SKILL_IDS`：保险领域专家，多个ID用英文逗号分隔。
- `CONTACT_TRACE_UPGRADE_SKILL_IDS`：客群提升领域专家，多个ID用英文逗号分隔。

接触表名固定写在 Mapper SQL 中，不提供表名配置项。

上线前核对：当前筛选 orgId 是否确实对应 brn_org_id（而非综合支行 cprh_brn_org_id）；接触表和技能表的数据完整性、业务时区；使用目标 CK 22.3.2.1 与代表性数据执行查询及 EXPLAIN。当前没有真实数据/执行计划，不声明线上性能达标。

新卡片位于执行概览/走势下方、支行明细上方；日期/机构/等级、卡片技能筛选和主动刷新/局部重试触发请求。两组各有独立名称多选框，保险仅首次默认配置首项，手动调整后可清空；两组清空均恢复本组全部配置；修改一组不改变另一组的所选技能及归因结果。技能筛选只影响证据归因，不改变接触客户数及占比分母。顶部技能变化、明细排序与翻页不重查，过期请求取消且不能覆盖新筛选结果。

## 本地 Mock

启用现有 `app.report.mock-enabled=true` 时，接触链路复用 `ReportMockDataSupport`，不访问 ClickHouse。真实 `ContactTraceDataSupportImpl` 与 `ReportClickHouseConfiguration` 均仅在开关关闭或未配置时注册，生产失败时不会回退到模拟数据。

Mock 复用筛选选项中的机构、客户经理与等级，以日期、经理、备注分类为种子生成稳定接触记录与技能证据，响应四项接触筛选；技能筛选只影响证据，不改变接触记录。包含两类备注及点击前/后、仅覆盖、推荐名单未覆盖情形；客户跨日、跨分类可重叠，复用领域累积器按周期去重并优先计入通过专家领域接触。不存在的机构或等级返回零客户。

模拟保险领域专家使用 `S03/S05`（保险保障/养老规划），客群提升领域专家使用 `S01/S04`（财富规划/资产配置），两组 configured=true，供本地展示三个指标和占比。生产技能使用实际配置；上述模拟编号不用于真实查询。


## 独立加载领域专家范围

`POST /api/v1/reports/contact-trace/scopes`，无必填请求参数，前端发送 `{}`。该接口只读取后端配置，不查询接触表或技能明细，不受统计日期、机构、等级及统计数据量限制。前端在首次进入卡片时与统计请求并行调用；统计首次失败时，仍可使用此接口返回的范围调整技能后重查。范围请求失败提供单独重试入口，统计成功返回的范围可作为已有数据的回退。

成功响应仍使用统一信封，`data` 为数组，固定顺序为分类1、分类2。每项字段如下：

| 字段 | 类型 | 可空 | 说明 |
| --- | --- | --- | --- |
| category | string | 否 | 1或2 |
| categoryName | string | 否 | 保险或客群提升 |
| groupName | string | 否 | 保险领域专家或客群提升领域专家 |
| configured | boolean | 否 | 是否配置真实编号；空配置或含xxx时为false |
| skillIds | string[] | 否 | 本组全量配置编号，保持配置顺序；可为空数组 |

结构示例（非真实数据）：

```json
{"code":200,"success":true,"message":"成功","data":[{"category":"1","categoryName":"保险","groupName":"保险领域专家","configured":true,"skillIds":["example-insurance"]},{"category":"2","categoryName":"客群提升","groupName":"客群提升领域专家","configured":false,"skillIds":["xxx"]}]}
```

此接口不返回统计数量，不以0伪装缺失数据。未配置范围为成功响应、configured=false；其他未预期异常沿用99999/success=false/data=null。查询失败时前端保留已取得的范围，统计值显示“—”；保险缺省或null使用配置首项，显式空数组使用全部配置；客群提升缺省或清空仍使用全部配置。
