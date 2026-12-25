import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MAPPER = ROOT / 'src/main/resources/clickhouse/ChainStatisticsMapper.xml'
TRACE_MAPPER = ROOT / 'src/main/resources/clickhouse/MonitorTraceMapper.xml'
TRACE_MODEL = ROOT / 'src/main/java/com/cmbchina/domain/monitor/model/MonitorTrace.java'
CHAIN_MONITOR = ROOT / 'docs/chain-monitor.html'


class ChainStatisticsSqlTest(unittest.TestCase):
    def chains_sql(self):
        xml = MAPPER.read_text()
        start = xml.index('<sql id="chains">')
        end = xml.index('</sql>', start)
        return xml[start:end]

    def test_chain_entry_uses_earliest_event_without_external_root_filter(self):
        chains = self.chains_sql()

        self.assertIn(
            'argMin(tuple(start_at, event_id, attempt, kind, bbk, sap)',
            chains,
        )
        self.assertNotIn("kind IN ('WORKFLOW','SERVICE')", chains)
        self.assertNotIn('HAVING countIf(is_start)', chains)

    def test_batch_events_without_expert_remain_chain_candidates(self):
        chains = self.chains_sql()

        self.assertNotIn(
            "AND agent_id != '' AND event_phase IN ('START', 'FINISH')",
            chains,
        )
        self.assertIn("'HTTP' AS kind", chains)

    def test_trace_query_can_filter_unattributed_chains(self):
        mapper = TRACE_MAPPER.read_text()
        model = TRACE_MODEL.read_text()

        self.assertIn('private boolean unattributedOnly;', model)
        self.assertIn('<if test="unattributedOnly">', mapper)
        self.assertIn("AND ifNull(agent_id, '') = ''", mapper)

    def test_failure_rank_value_and_unit_share_one_aligned_cell(self):
        html = CHAIN_MONITOR.read_text()

        self.assertIn('<span class="rank-value">'+"'+g[key]+'"+'</span>', html)
        self.assertIn('<span class="rank-unit">\'+(key===\'f\'?\'次\':\'ms\')+\'</span>', html)


if __name__ == '__main__':
    unittest.main()
