# 支行执行明细数据库分页实施计划

**目标：** 明细在数据库内按完整筛选聚合、排序、分页，前端只加载当前页；排行榜继续基于全范围。

**实现：** 在新增ReportStatisticsMapper中提取三组聚合为可复用SQL片段，以UNION ALL合并支行计数后统一排序LIMIT/OFFSET；窗口COUNT返回总数，越界空页再查询总数。Legacy保持不变。新增高低榜接口一次返回两个榜单，不复用当前页。

**技术：** MySQL8、MyBatis、Spring Boot、React18、TypeScript、Ant Design现有Pagination。

- [x] 新增SQL样例回归：两页不重复、全局排序、同码不同分行、空结果/越界总数、零分母排后、高低榜不受分页影响。
- [x] 增加pageNo/pageSize参数（默认1/20，1至100条）、响应total/pageNo/pageSize；领域分页模型及数据支持仅返回当前页。
- [x] 提取schedule/result/action共享SQL片段，分页和榜单复用，保留任务、推荐及行为口径。
- [x] 接入前端分页、总条数、切换筛选/排序回首页、独立榜单请求；保留CSV全量导出，仅导出点击时逐页请求。
- [x] 同步接口文档；执行Python语义检查、前端测试/格式/类型/lint/build、Java门禁；记录环境阻塞。

验证结果：本地Python语义与静态检查、前端测试/格式/类型/lint/build通过；Java门禁已尝试，因Maven/JDK不可用未完成，实库及浏览器交互未验证。
