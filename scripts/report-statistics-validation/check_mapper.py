import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
MAPPER_XML = ROOT / "src/main/resources/mapper/report/ReportStatisticsMapper.xml"
MAPPER_JAVA = ROOT / "src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportStatisticsMapper.java"
DATA_SUPPORT = ROOT / "src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportDataSupportImpl.java"
EXECUTION_SERVICE = ROOT / "src/main/java/com/cmbchina/application/report/service/ExecutionReportApplicationServiceImpl.java"
REPORT_SERVICE = ROOT / "src/main/java/com/cmbchina/application/report/service/ReportApplicationServiceImpl.java"
PLAN_SERVICE = ROOT / "src/main/java/com/cmbchina/application/report/service/PlanCoverageApplicationServiceImpl.java"
QUERY_EXECUTOR = ROOT / "src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportQueryExecutorImpl.java"


class ReportStatisticsMapperTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.xml_text = MAPPER_XML.read_text(encoding="utf-8") if MAPPER_XML.exists() else ""
        cls.root = ET.fromstring(cls.xml_text) if cls.xml_text else None
        cls.statements = {} if cls.root is None else {
            node.attrib["id"]: node
            for node in cls.root
            if node.tag in {"select", "sql"} and "id" in node.attrib
        }
        cls.java_text = MAPPER_JAVA.read_text(encoding="utf-8") if MAPPER_JAVA.exists() else ""
        cls.support_text = DATA_SUPPORT.read_text(encoding="utf-8") if DATA_SUPPORT.exists() else ""
        cls.execution_service_text = EXECUTION_SERVICE.read_text(encoding="utf-8") if EXECUTION_SERVICE.exists() else ""
        cls.report_service_text = REPORT_SERVICE.read_text(encoding="utf-8") if REPORT_SERVICE.exists() else ""
        cls.plan_service_text = PLAN_SERVICE.read_text(encoding="utf-8") if PLAN_SERVICE.exists() else ""

    def expanded_sql(self, name):
        def expand(node):
            if node.tag == "include":
                return expand(self.statements[node.attrib["refid"]])
            return (node.text or "") + "".join(expand(child) + (child.tail or "") for child in node)
        return " ".join(expand(self.statements[name]).split())

    def test_mapper_files_exist(self):
        self.assertTrue(MAPPER_XML.exists())
        self.assertTrue(MAPPER_JAVA.exists())

    def test_independent_fact_queries_use_bounded_executor(self):
        executor_text = QUERY_EXECUTOR.read_text(encoding="utf-8")
        support_interface_text = (ROOT / "src/main/java/com/cmbchina/domain/report/support/ReportDataSupport.java").read_text(encoding="utf-8")
        self.assertIn("new ThreadPoolExecutor(THREAD_COUNT, THREAD_COUNT", executor_text)
        self.assertIn("new ArrayBlockingQueue<Runnable>(QUEUE_CAPACITY)", executor_text)
        self.assertIn("private static final int THREAD_COUNT = 4", executor_text)
        self.assertIn("queryExecutor.execute(queries)", self.support_text)
        self.assertIn("aggregateDimensions(", support_interface_text)
        self.assertIn("data.aggregateDimensions(scopedQuery", self.execution_service_text)
        facts = self.support_text.split("private List<List<ReportStatisticsPo>> executeFacts(", 1)[1].split("private Map<List<String>, ReportStatisticsPo> mergeFacts(List", 1)[0]
        self.assertLess(facts.index("scheduleStats(query, dimension)"), facts.index("resultStats(query, dimension)"))
        self.assertLess(facts.index("resultStats(query, dimension)"), facts.index("actionStats(query, dimension)"))
        self.assertIn("queryExecutor.execute(Lists.<Callable<Object>>newArrayList(", self.report_service_text)

    def test_query_executor_propagates_failures_and_preserves_result_order(self):
        executor_text = QUERY_EXECUTOR.read_text(encoding="utf-8")
        self.assertIn("results.add(future.get())", executor_text)
        self.assertIn("throw (RuntimeException) cause", executor_text)
        self.assertIn("cancel(futures)", executor_text)

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_mapper_has_queries_for_each_fact_group(self):
        self.assertTrue(
            {"scheduleStats", "coverageStats", "resultStats", "actionStats", "aggregateOptions"}.issubset(
                self.statements
            )
        )

    @unittest.skipUnless(MAPPER_XML.exists() and MAPPER_JAVA.exists(), "mapper has not been implemented")
    def test_mapper_statement_ids_match_java_methods(self):
        selects = {node.attrib["id"] for node in self.root if node.tag == "select"}
        methods = set(re.findall(r"(?:List<Report(?:Statistics|SkillOption)Po>|long)\s+(\w+)\s*\(", self.java_text))
        self.assertEqual(selects, methods)

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_filter_options_use_chinese_names_and_keep_skill_ids(self):
        for statement in ("filterSkills", "filterTaskSkills"):
            self.assertIn(statement, self.statements)
            sql = " ".join("".join(self.statements[statement].itertext()).split())
            self.assertRegex(sql, r"(?:k\.)?skill_id AS id")
            self.assertRegex(sql, r"NULLIF\((?:k\.)?cn_name, ''\)")
            self.assertNotIn("skill_name", sql)
            self.assertIn("statisticsMapper." + statement + "(", self.support_text)
            self.assertNotIn("legacyMapper." + statement + "(", self.support_text)

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_success_metrics_use_job_join_without_result_skill_match(self):
        sql = self.expanded_sql("resultStats")
        self.assertIn("j.skill_ids = c.sence_id", sql)
        self.assertIn("r.result_type = 'plan'", sql)
        self.assertIn("r.is_latest_success = 1", sql)
        self.assertNotIn("r.status", sql)
        self.assertIn("COUNT(DISTINCT CONCAT(trace_id, custuid))", sql)
        self.assertIn("COUNT(DISTINCT custuid)", sql)
        self.assertNotIn("result_skill_id", sql)
        self.assertIn("r.tenant_id AS result_tenant_id", sql)
        self.assertIn("JOIN swe_cron_result_index r ON r.job_id = j.id AND r.execution_at", sql)
        self.assertNotIn("r.skill_id = c.sence_id", sql)
        self.assertIn("COUNT(DISTINCT result_tenant_id) AS user_count", sql)
        self.assertNotIn("CASE WHEN", sql)
        self.assertIn("COUNT(DISTINCT result_tenant_id)", sql)
        self.assertIn("r.execution_at >= CAST(c.execute_day AS DATE)", sql)

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_action_metrics_keep_independent_conditions_and_left_join_contacts(self):
        sql = self.expanded_sql("actionStats")
        self.assertIn("a.event_type = 'preview_view' AND a.template_type = 'sub'", sql)
        self.assertIn("a.button_type = 'insight'", sql)
        self.assertIn("a.button_type = 'phone'", sql)
        self.assertIn("LEFT JOIN swe_skill_contact_detail d ON d.click_id = a.id", sql)
        self.assertIn("COUNT(DISTINCT CASE WHEN", sql)
        self.assertNotRegex(sql, r"(?i)WHERE[^<]*d\.cust_uid\s+IS\s+NOT\s+NULL")

    @unittest.skipUnless(MAPPER_XML.exists() and MAPPER_JAVA.exists(), "mapper has not been implemented")
    def test_new_mapper_contains_no_legacy_latest_execution_or_skill_list_filter(self):
        lowered = self.xml_text.lower()
        for name in ("scheduleStats", "resultStats", "actionStats"):
            self.assertNotIn("row_number()", self.expanded_sql(name).lower())
        self.assertNotIn("created_at", lowered)
        self.assertNotRegex(lowered, r"sence_id\s+in\s*<foreach")
        self.assertRegex(self.java_text, r"interface\s+ReportStatisticsMapper")

    def test_branches_use_database_order_and_paging(self):
        sql = self.expanded_sql("branchPage")
        self.assertIn("LIMIT #{pageSize} OFFSET #{offset}", sql)
        self.assertIn("COUNT(*) OVER() AS total_count", sql)
        self.assertNotIn("${", self.xml_text)
        method = self.execution_service_text.split("public ExecutionBranchesResponse branches(", 1)[1].split("@Override", 1)[0]
        self.assertIn("data.branchPage(", method)
        self.assertNotIn("data.aggregates(", method)

        self.assertNotIn(".sort(", method)
        ranks = self.expanded_sql("branchRankings")
        self.assertIn("WHERE recommended_customer_count > 0", ranks)
        self.assertIn("top_rank <= 10 OR bottom_rank <= 10", ranks)
        self.assertNotIn("LIMIT", ranks)

    def test_shared_result_manager_count_reaches_both_average_calculations(self):
        self.assertNotIn("taskUserCount", self.support_text)
        converter = (ROOT / "src/main/java/com/cmbchina/infrastructure/report/dao/converter/ReportDataConverter.java").read_text()
        self.assertNotIn("taskUserCount", converter)
        summary_service = (ROOT / "src/main/java/com/cmbchina/application/report/service/ReportApplicationServiceImpl.java").read_text()
        self.assertIn("average(current.getTaskCount(), current.getUserCount())", summary_service)
        self.assertIn("average(totals.getTaskCount(), totals.getUserCount())", self.execution_service_text)
        self.assertIn("average(current.getRecommendedCustomerCount(), current.getUserCount())", summary_service)
        self.assertIn("average(totals.getRecommendedCustomerCount(), totals.getUserCount())", self.execution_service_text)

    def test_planning_option_lookups_remain_on_legacy_mapper(self):
        method = self.support_text.split("aggregateOptions(ReportQuery query", 1)[1]
        self.assertRegex(method, r"if\s*\(planOnly\s*\|\|\s*executedOnly\s*\|\|\s*dimension\s*!=\s*com\.cmbchina\.domain\.report\.model\.ReportDimension\.MANAGER_SKILL\)")

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_branch_dimensions_join_and_project_organization(self):
        self.assertGreaterEqual(self.xml_text.count("dimension.name() == 'BANK'"), 5)
        self.assertGreaterEqual(self.xml_text.count("u.first_bbk_id AS bbk_id"), 3)
        self.assertNotIn("t.deleted", self.xml_text)

    def test_largest_loss_selects_the_largest_unrounded_rate(self):
        method = self.execution_service_text.split("private ExecutionLossResponse loss(", 1)[1].split(
            "@Override\n    public ExecutionBranchesResponse branches(", 1
        )[0]
        self.assertRegex(method, r"ExecutionCalculations\.compare\([\s\S]*?\)\s*>\s*0")

    def test_planning_service_rejects_multi_skill_filters(self):
        self.assertRegex(self.plan_service_text,
                         r"getSkillIds\(\)\.size\(\)\s*>\s*1[\s\S]{0,180}技能筛选仅支持单选")


if __name__ == "__main__":
    unittest.main()
