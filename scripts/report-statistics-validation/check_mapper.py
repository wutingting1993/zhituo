import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
MAPPER_XML = ROOT / "src/main/resources/mapper/report/ReportStatisticsMapper.xml"
MAPPER_JAVA = ROOT / "src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportStatisticsMapper.java"
DATA_SUPPORT = ROOT / "src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportDataSupportImpl.java"
EXECUTION_SERVICE = ROOT / "src/main/java/com/cmbchina/application/report/service/ExecutionReportApplicationServiceImpl.java"
PLAN_SERVICE = ROOT / "src/main/java/com/cmbchina/application/report/service/PlanCoverageApplicationServiceImpl.java"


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
        cls.plan_service_text = PLAN_SERVICE.read_text(encoding="utf-8") if PLAN_SERVICE.exists() else ""

    def test_mapper_files_exist(self):
        self.assertTrue(MAPPER_XML.exists())
        self.assertTrue(MAPPER_JAVA.exists())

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
        methods = set(re.findall(r"List<ReportStatisticsPo>\s+(\w+)\s*\(", self.java_text))
        self.assertEqual(selects, methods)

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_success_metrics_use_schedule_day_and_single_skill_join(self):
        sql = " ".join("".join(self.statements["resultStats"].itertext()).split())
        self.assertIn("j.skill_ids = c.sence_id", sql)
        self.assertIn("r.result_type = 'plan'", sql)
        self.assertIn("r.is_latest_success = 1", sql)
        self.assertIn("r.status = 'SUC'", sql)
        self.assertIn("COUNT(DISTINCT CONCAT(trace_id, custuid))", sql)
        self.assertIn("COUNT(DISTINCT custuid)", sql)
        self.assertIn("r.tenant_id AS result_tenant_id", sql)
        self.assertIn("COUNT(DISTINCT result_tenant_id)", sql)
        self.assertIn("r.execution_at >= CAST(c.execute_day AS DATE)", sql)

    @unittest.skipUnless(MAPPER_XML.exists(), "mapper has not been implemented")
    def test_action_metrics_keep_independent_conditions_and_left_join_contacts(self):
        sql = " ".join("".join(self.statements["actionStats"].itertext()).split())
        self.assertIn("a.event_type = 'preview_view' AND a.template_type = 'sub'", sql)
        self.assertIn("a.button_type = 'insight'", sql)
        self.assertIn("a.button_type = 'phone'", sql)
        self.assertIn("LEFT JOIN swe_skill_contact_detail d ON d.click_id = a.id", sql)
        self.assertIn("COUNT(DISTINCT CASE WHEN", sql)
        self.assertNotRegex(sql, r"(?i)WHERE[^<]*d\.cust_uid\s+IS\s+NOT\s+NULL")

    @unittest.skipUnless(MAPPER_XML.exists() and MAPPER_JAVA.exists(), "mapper has not been implemented")
    def test_new_mapper_contains_no_legacy_latest_execution_or_skill_list_filter(self):
        lowered = self.xml_text.lower()
        self.assertNotIn("row_number()", lowered)
        self.assertNotIn("created_at", lowered)
        self.assertNotRegex(lowered, r"sence_id\s+in\s*<foreach")
        self.assertRegex(self.java_text, r"interface\s+ReportStatisticsMapper")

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
