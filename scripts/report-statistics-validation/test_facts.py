"""Small local fixtures exercise rendered SQL; this is not MySQL/MyBatis validation."""

import ast
import re
import sqlite3
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
XML = ROOT / "src/main/resources/mapper/report/ReportStatisticsMapper.xml"


class RenderedFactTest(unittest.TestCase):
    def setUp(self):
        self.nodes = {node.attrib["id"]: node for node in ET.parse(XML).getroot()}
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.row_factory = sqlite3.Row
        self.db.create_function("CONCAT", 2, lambda a, b: None if a is None or b is None else str(a) + str(b))
        self.db.executescript("""
            CREATE TABLE swe_plan_sence_cron(plan_id TEXT, sence_id TEXT, execute_day TEXT);
            CREATE TABLE swe_wealth_plan_targets(plan_id TEXT, sap_id TEXT);
            CREATE TABLE rm_jkh_user_info(user_id TEXT, first_bbk_id TEXT, first_bbk_nm TEXT,
                org_id TEXT, org_nm TEXT, user_name TEXT, pst_lvl TEXT);
            CREATE TABLE swe_marketplace_skills(skill_id TEXT, source_id TEXT, cn_name TEXT);
            CREATE TABLE swe_cron_jobs(id TEXT, plan_id TEXT, skill_ids TEXT, tenant_id TEXT, source_id TEXT, status TEXT);
            CREATE TABLE swe_cron_result_index(job_id TEXT, skill_id TEXT, trace_id TEXT, custuid TEXT,
                tenant_id TEXT, execution_at TEXT, result_type TEXT, is_latest_success INTEGER, status TEXT);
            CREATE TABLE swe_cron_executions(job_id TEXT, trace_id TEXT, actual_time TEXT);
            CREATE TABLE swe_html_preview_click_events(id TEXT, cron_task_id TEXT, trace_id TEXT,
                clicked_at TEXT, event_type TEXT, template_type TEXT, button_type TEXT, customer_id TEXT);
            CREATE TABLE swe_skill_contact_detail(click_id TEXT, cust_uid TEXT);
            INSERT INTO swe_plan_sence_cron VALUES
                ('P1','S1','2026-12-01'), ('P1','S1','2026-12-02'),
                ('P2','S2','2026-12-01'), ('P3','S1','2026-12-01'), ('P4','S3','2026-12-01');
            INSERT INTO swe_wealth_plan_targets VALUES ('P1','M1'),('P2','M2'),('P3','M3'),('P4','M3');
            INSERT INTO rm_jkh_user_info VALUES
                ('M1','B1','分行一','O1','支行一','经理一','L1'),
                ('M2','B2','分行二','O1','支行二','经理二','L2'),
                ('M3','B1','分行一','O2','支行三','经理三','L2');
            INSERT INTO swe_marketplace_skills VALUES ('S1','RMASSIST','技能一'),('S2','RMASSIST','技能二');
            INSERT INTO swe_cron_jobs VALUES
                ('J1','P1','S1','M1','RMASSIST','active'), ('J2','P2','S2','M2','RMASSIST','active'),
                ('J3','P4','S3','M3','RMASSIST','active'), ('J4','P1','S1','M1','RMASSIST','deleted'),
                ('J5','P1','S1','M1','OTHER','active');
            INSERT INTO swe_cron_result_index VALUES
                ('J1','S1','T1','C1','R1','2026-12-01 00:00:00','plan',1,'SUC'),
                ('J1','S1','T1','C1','R1','2026-12-01 00:00:00','plan',1,'SUC'),
                ('J1','S1','T1','C2','R1','2026-12-01 10:00:00','plan',1,'SUC'),
                ('J1','S1','T2','C1','R2','2026-12-02 00:00:00','plan',1,'SUC'),
                ('J2','S2','T3','C1','R3','2026-12-01 12:00:00','plan',1,'SUC'),
                ('J1','S1','BAD','C3','R4','2026-12-03 00:00:00','plan',1,'SUC'),
                ('J1','S1','BAD','C3','R4','2026-12-01 12:00:00','plan',0,'SUC'),
                ('J1','S1','BAD','C3','R4','2026-12-01 12:00:00','other',1,'SUC'),
                ('J1','S1','BAD','C3','R4','2026-12-01 12:00:00','plan',1,'ERR'),
                ('J4','S1','BAD','C3','R4','2026-12-01 12:00:00','plan',1,'SUC'),
                ('J5','S1','BAD','C3','R4','2026-12-01 12:00:00','plan',1,'SUC');
            INSERT INTO swe_cron_executions VALUES
                ('J1','T1','2026-12-01 10:00:00'), ('J1','T2','2026-12-02 10:00:00'),
                ('J2','T3','2026-12-01 12:00:00'), ('J3','T4','2026-12-01 12:00:00');
            INSERT INTO swe_html_preview_click_events VALUES
                ('A1','J1','T1','2026-12-01 12:00:00','preview_view','sub',NULL,'C1'),
                ('A2','J1','T1','2026-12-01 12:00:00','other',NULL,'insight','C2'),
                ('A3','J1','T1','2026-12-01 12:00:00','other',NULL,'phone','C3'),
                ('A4','J1','T1','2026-12-01 12:00:00','button_click',NULL,'plan','C4'),
                ('A5','J1','T1','2026-12-01 12:00:00','preview_view','main',NULL,'EXCLUDED'),
                ('A6','J1','T1','2026-12-02 00:00:00','preview_view','sub',NULL,'WRONG_DAY'),
                ('A7','J1','T1','2026-12-01 12:00:00','preview_view','sub',NULL,'C5'),
                ('A8','J2','T3','2026-12-01 12:00:00','preview_view','sub',NULL,'C1'),
                ('A9','J3','T4','2026-12-01 12:00:00','preview_view','sub',NULL,'C6'),
                ('A10','J1','T2','2026-12-02 12:00:00','preview_view','sub',NULL,'C1'),
                ('A11','J1','WRONG_TRACE','2026-12-01 12:00:00','preview_view','sub',NULL,'EXCLUDED');
            INSERT INTO swe_skill_contact_detail VALUES
                ('A1','D1'),('A1','D1'),('A2','EXCLUDED'),('A3','EXCLUDED'),
                ('A4','D2'),('A8','D1'),('A9','D3');
        """)

    def condition(self, expression, dimension, filters):
        expression = expression.replace("dimension.name()", repr(dimension))
        expression = expression.replace("!query.skillIds.isEmpty()", repr(bool(filters.get("skillId"))))
        expression = re.sub(r"query\.(bbkId|orgId|level)", lambda m: repr(filters.get(m[1])), expression)
        expression = re.sub(r"\bnull\b", "None", expression)
        tree = ast.parse(expression, mode="eval")
        permitted = (ast.Expression, ast.Constant, ast.Compare, ast.Eq, ast.NotEq, ast.BoolOp, ast.And, ast.Or)
        if not all(isinstance(node, permitted) for node in ast.walk(tree)):
            raise AssertionError("Unsupported test expression: " + expression)
        return eval(compile(tree, "<mapper-test>", "eval"), {"__builtins__": {}})

    def render(self, node, dimension, filters):
        if node.tag == "include":
            return self.render(self.nodes[node.attrib["refid"]], dimension, filters)
        if node.tag == "if" and not self.condition(node.attrib["test"], dimension, filters):
            return ""
        if node.tag == "choose":
            for child in node:
                if child.tag == "otherwise" or self.condition(child.attrib["test"], dimension, filters):
                    return self.render(child, dimension, filters)
            return ""
        return (node.text or "") + "".join(self.render(child, dimension, filters) + (child.tail or "") for child in node)

    def query(self, statement, dimension="TOTAL", **filters):
        sql = self.render(self.nodes[statement], dimension, filters)
        sql = sql.replace("DATE_ADD(CAST(c.execute_day AS DATE), INTERVAL 1 DAY)", "datetime(c.execute_day, '+1 day')")
        sql = sql.replace("CAST(c.execute_day AS DATE)", "date(c.execute_day)")
        sql = sql.replace("COUNT(DISTINCT u.first_bbk_id, u.org_id)",
                          "COUNT(DISTINCT u.first_bbk_id || char(0) || u.org_id)")
        sql = re.sub(r"#\{query\.(\w+)(\[0\])?\}",
                     lambda m: ":" + ("skillId" if m[1] == "skillIds" else m[1]), sql)
        params = dict(startDate="2026-12-01", endDate="2026-12-02", **filters)
        return [dict(row) for row in self.db.execute(sql, params)]

    def test_success_counts_are_distinct_at_requested_grain_and_use_result_managers(self):
        total = self.query("resultStats")[0]
        self.assertEqual((total["task_count"], total["recommended_customer_count"], total["user_count"]), (4, 2, 3))
        days = self.query("resultStats", "DAY")
        self.assertEqual([row["task_count"] for row in days], [3, 1])
        self.assertEqual(sum(row["recommended_customer_count"] for row in days), 3)
        self.assertNotEqual(sum(row["recommended_customer_count"] for row in days), total["recommended_customer_count"])

    def test_actions_keep_views_without_contacts_and_independent_button_conditions(self):
        total = self.query("actionStats")[0]
        self.assertEqual((total["viewed_customer_count"], total["insight_customer_count"],
                          total["call_customer_count"], total["contacted_customer_count"]), (3, 1, 1, 3))
        branch = self.query("actionStats", "TOTAL", bbkId="B1", orgId="O2")[0]
        self.assertEqual((branch["viewed_customer_count"], branch["contacted_customer_count"]), (1, 1))
        self.assertEqual(self.query("resultStats", "TOTAL", bbkId="B1", orgId="O2"), [])

    def test_schedule_keeps_unexecuted_plans_and_unnamed_skills(self):
        total = self.query("scheduleStats")[0]
        self.assertEqual((total["plan_count"], total["skill_count"]), (4, 3))
        rows = self.query("scheduleStats", "SKILL", bbkId="B1", orgId="O2")
        self.assertEqual({row["key"] for row in rows}, {"S1", "S3"})
        unnamed = next(row for row in rows if row["key"] == "S3")
        self.assertIsNone(unnamed["skill_name"])

    def test_branch_key_keeps_same_org_code_in_different_banks_separate(self):
        rows = self.query("resultStats", "BRANCH")
        self.assertEqual({(r["key"], r["second_key"]) for r in rows}, {("B1", "O1"), ("B2", "O1")})
        self.assertEqual(self.query("coverageStats")[0]["covered_sub_branch_count"], 3)

    def test_all_active_dimensions_and_filter_combinations_render_executable_sql(self):
        for dimension in ["TOTAL", "DAY", "BANK", "BRANCH", "MANAGER", "SKILL", "MANAGER_SKILL"]:
            for filters in [{}, {"bbkId": "B1"}, {"orgId": "O1"}, {"level": "L2"}, {"skillId": "S1"},
                            {"bbkId": "B1", "orgId": "O1", "level": "L1", "skillId": "S1"}]:
                for statement in ["scheduleStats", "resultStats", "actionStats"]:
                    with self.subTest(dimension=dimension, filters=filters, statement=statement):
                        self.query(statement, dimension, **filters)
        options = self.query("aggregateOptions", "MANAGER_SKILL", bbkId="B1", orgId="O2")
        self.assertEqual({(r["key"], r["second_key"]) for r in options}, {("M3", "S1"), ("M3", "S3")})


if __name__ == "__main__":
    unittest.main()
