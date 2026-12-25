# 2026-12-14 支行数据库分页补充

- 支行明细已从Java全量排序改为ReportStatisticsMapper.branchPage数据库聚合、排序和LIMIT/OFFSET，正常页同时用COUNT窗口返回总数；越界空页使用branchCount补总数。
- 原排程、推荐、行为三组SQL提取为共享片段，按支行聚合后UNION ALL合并，各类计数只来自所属事实组；不存在先分页后统计或以人员/日期计数相加代替支行去重。
- 新增branchRankings一次取全范围查看率高低各10行，前端不再基于当前页计算排行榜。
- 本轮13项Mapper静态检查、11项SQLite渲染SQL样例通过；样例日期及DECIMAL商分别适配为SQLite日期函数和浮点商，仅验证语义，不能代替MySQL精度或性能验证。
- Java质量门禁因缺少Maven/兼容JDK未完成；MySQL实际执行、EXPLAIN、Java编译/架构及浏览器交互验证仍待具备环境后执行。

历史记录如下，不能视作本轮分页SQL的实库验证：

# 其余报表接口 SQL 聚合功能验证

## 当前报表新 Mapper 实现状态（2026-12-14）

本轮新增独立 `ReportStatisticsMapper`，并将原 `ReportMapper` 重命名为 `LegacyReportMapper`，旧 XML 的查询语句保持不变，仅 namespace 随接口名称调整。当前顶部汇总和未标记规划专用的统计维度改走新 Mapper；规划专用维度和未迁移的明细读取继续走 Legacy Mapper。客户经理技能选项仅在 `MANAGER_SKILL` 维度使用新 Mapper，其余规划展示选项保留旧查询。

本轮本地静态核对：

- `python3 scripts/report-statistics-validation/check_mapper.py`：10项检查通过，覆盖 Mapper 查询组与接口 statement 对应、任务及结果经理去重口径、排程日期和技能等值关联、分行维度关联、行为/接触条件、遗留最新执行/技能多值筛选排除、规划展示查询路由、最大流失环节选择及规划服务单技能校验。
- `python3 scripts/report-statistics-validation/test_facts.py`：5项内存 fixture 检查通过。测试从 Mapper XML 片段渲染各活跃维度和筛选组合，在 SQLite 中验证去重粒度、分行复合键、空技能名、无行为行保留、按钮与接触计数及日期边界。它不是 MyBatis 绑定、MySQL 语法/结果或执行计划验证。
- Python `xml.etree.ElementTree` 成功解析 Legacy 与新 Mapper XML；namespace 分别匹配对应 Java Mapper。
- `git diff --check` 通过。
- 未进行数据库对照、测试库抽样或 `EXPLAIN`；SQL结果和索引命中仍待数据库验证。
- `bash scripts/java-quality.sh verify --changed` 与 `bash scripts/backend-gate.sh src/main/java/` 尚不能执行到Java检查：当前环境没有可用的Java Runtime，也没有Maven命令。不得据此宣称Java格式、编译、架构或MyBatis运行时绑定通过。

SQL 的运行结果与索引建议需以后续测试库证据补充，不以静态字符串检查或XML解析代替。

2026-11-13，本机MySQL zhituo现有验证数据。仅只读查询，未造数、未插入/更新/删除数据库记录，未做性能测试。

## 改造范围

其余10个统计接口（7个执行视角、3个规划视角）改为显式JOIN和非递归CTE聚合，summary复用公共范围CTE，filters保持候选项查询。Java接收总体、日期或维度汇总和必要技能展示关系，不接收客户级推荐、点击或接触明细。

分组由ReportDimension固定枚举选择，不拼接请求提供的SQL列名。数据库先分维度去重再聚合；总体与机构基准独立计算，不累加分组客户数。Java仍负责比率、未舍入差值比较、排序、TOPN、诊断、响应树和日期补零。

特别保留：规划覆盖和来源结构只使用已执行记录；规划明细保留符合条件的待执行任务及来源数量。参与度单独聚合有区间排程的任务分母及查看客户经理分子，不读取推荐结果。规划覆盖、来源结构不读取客户行为，规划明细来源标签仍只筛选列表。

重复编号展示值使用MIN确定取值，原明细路径首条无稳定顺序。执行时间并列沿用summary已引入的主键倒序选取，仍属于允许任取一条的边界；所有接口字段、必填/可空、错误码、参数与统计公式不变。

## 功能对照

- 基线源码：/private/tmp/zhituo-report-sql-baseline，本次改造前复制的当前工作区，不是Git历史构建产物；保留原10个接口明细计算及此前summary聚合。
- 基线服务18111，改造服务18112，共用同一本机验证库；不替换已有服务。
- 实际命令：`python3 scripts/report-sql-validation/verify.py`，退出码0，**423/423通过**。
- [验证脚本](../scripts/report-sql-validation/verify.py)、[完整请求和响应](../scripts/report-sql-validation/results.json)。比较HTTP状态与完整JSON，不忽略字段、null、数组顺序或错误文案；分行summary额外断言非零规划及客户，避免两边空结果伪通过。

| 接口后缀 | 对照数量 |
| --- | ---: |
| summary | 33 |
| execution-overview | 33 |
| plan-coverage | 33 |
| plan-sources | 39 |
| execution-trend | 33 |
| attention-branches | 33 |
| execution-branches | 61 |
| skill-participation | 51 |
| execution-branches/managers | 33 |
| execution-branches/skills | 31 |
| plan-coverage/details | 41 |
| filters | 2 |

覆盖两套既有数据：全行/分行/支行、等级、单多技能、组合条件、区间首尾日期、空范围、未知技能、机构不匹配、空/null技能数组、NULL执行链路、无执行以及205名客户经理批次数据。覆盖客户经理和技能下钻、分行规划下钻、4种来源、7种支行排序及升降序、3种参与度排序与TOP1/5/100、来源TOP1/5/100，以及日期倒置、非法排序/TOPN/来源和下钻超范围。

对应计划重点：跨维度独立去重由总体/支行/客户经理/技能及规划响应对照覆盖；待执行与参与度分母由无执行及排程数据覆盖；规划来源标签由四类标签及分行下钻覆盖；精确排序、null及日期补零由排序与空日期区间覆盖。没有为极近舍入边界额外造数，不将比较相同的零值称为非零阈值专项验证。

## 静态、构建与审阅

实际使用README指定JDK8。

- `bash scripts/java-quality.sh verify`指定9个新增/修改Java文件：ReportAggregate、ReportDimension、ReportAggregatePo、ReportDataSupport、ReportMapper、ReportDataSupportImpl、ReportDataConverter、ExecutionReportApplicationServiceImpl、PlanCoverageApplicationServiceImpl，退出码0。
- `bash scripts/backend-gate.sh src/main/java/`：92个Java文件静态、格式、编译及架构检查通过，退出码0；架构检查1项，失败0、错误0。初次与格式化并行执行时发现两处长行，格式化完成后重跑全量门禁通过。
- Mapper XML解析和Python脚本ast.parse通过；未配置Python lint，不将语法检查视为完整静态检查。
- 检查两个应用服务不再调用findExecutions/findRecommendations/findActions/findContacts；新增SQL无SELECT *或客户端SQL字符串插值。
- 独立只读审阅对照基线，未发现确定的口径遗漏。

初轮服务加载了尚未替换GROUPS保留字的旧资源，execution-overview SQL报错；CTE改名report_groups并重启后完整423项通过。最终results.json仅记录成功轮次，不隐藏该修正过程。

## 限制及清理

现有数据功能一致不代表任意数据、并发稳定性或生产规模性能。未新增大小写UID、重复技能名称、同时间并列执行、非零流失并列、极近±3pp等专项数据；相关边界经过SQL审阅，但不宣称全部已运行覆盖。未增加索引、未做执行计划分析或测量提速。基线副本保留供复核；临时服务验证后停止，复验需重新启动服务。

## 查询并发调度（2026-12-14）

为缩短报表接口等待时间，汇总接口的排程、任务结果、客户行为和覆盖支行4条独立查询并发执行；筛选接口的机构、技能、等级查询并发执行；客户经理/技能下钻中的总体与明细两个维度共6条统计SQL并发执行。所有结果仍在请求线程按原顺序合并，响应结构及业务口径不变。支行空页后的总数查询、依赖前序结果的批次查找继续串行。

并发由4个专用工作线程及容量64的有界等待队列承载；队列满时施加背压，不额外创建线程。查询异常向上传递并取消尚未完成的同批任务，不生成部分统计响应。并行可能增加单请求瞬时数据库连接占用，当前环境未测生产连接池容量、数据库负载或接口耗时；上线前应结合生产连接池配置和服务端监控验证并发查询对数据库的影响。

## 2026-12-15 增量优化

- 顶部汇总规划、技能、覆盖支行改为单条summaryScheduleStats，汇总由4条SQL减为3条；通过LEFT JOIN保留无目标/无机构信息的排程，机构、等级条件仍由WHERE筛选。
- 下钻名称和技能选项查询与维度统计并行提交，不在工作线程等待子任务；失败时在finally取消尚未完成的辅助查询。技能下钻TOTAL只读取排程、推荐结果，省去未使用的行为SQL，SKILL维度行为统计不变。
- 支行明细默认viewRate desc；同率时按推荐客户数降序，再按机构编码稳定排序，和高位榜一致。排行榜仍独立执行，分页不触发排行榜请求，不宣称默认排序能减少扫描。
- 新增渲染SQL样例覆盖合并前后计数、机构/等级/技能筛选、空结果、无目标排程，以及同率时明细与排行榜的顺序；前端覆盖默认状态、分页请求参数和被查看率表头降序状态。SQLite样例不能替代MySQL执行计划、JDBC并发或性能验证。

本轮实际校验：check_mapper.py共15项、test_facts.py共13项通过；前端format:check、typecheck、lint、build及npm test共10项通过（构建保留既有ECharts分包及大包警告）；两个仓库git diff --check通过。后端verify及backend-gate均因缺少Maven/兼容JDK而未执行到Java检查，不代表编译、架构、JDBC并发或提速通过。前端默认排序以请求参数及SSR表头渲染自动化测试验证；浏览器验证所需临时本地服务被沙箱禁止监听，升级执行的自动审批因模型配置缺失而未完成，因此本轮无浏览器实测结论。

## 2026-12-15 排行榜口径调整及支行合并查询

此节替代前文“榜单仅日期/分行、明细与榜单独立调用”的历史描述。排行榜现叠加全部筛选，execution-branches增加includeRankings和topRows/bottomRows，采用branchView一次声明分支聚合，再计算分页、总数和可选高低榜；聚合内GROUP BY阻止CTE合并，具体物化及耗时仍需MySQL EXPLAIN验证。META总数行覆盖空集和空页，不再执行二次branchCount。旧分页、计数和独立排行榜Mapper未删除，独立榜单接口同步完整筛选供兼容；新页面不再调用独立榜单接口。

回归覆盖7类排序的两个方向及6类筛选范围，合并查询与原分页/排行榜查询的结果、行序、计数一致；覆盖includeRankings=false、空范围、越界页、全零分母，确保页面的零推荐支行保留、榜单排除。此为SQLite渲染样例，不替代MySQL/MyBatis运行或性能测试。
