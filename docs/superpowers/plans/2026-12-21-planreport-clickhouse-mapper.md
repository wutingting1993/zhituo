# PlanReport CK Mapper Implementation Plan

> **For agentic workers:** Use inline execution in this session. Steps use checkbox syntax for tracking.

**Goal:** Route PlanReportNext statistics to a ClickHouse mapper querying `zhituo_skill_detail_all FINAL`, while preserving the existing TDsql/MySQL mappers and filters candidates.

**Architecture:** Add a report-specific CK mapper interface/XML using the existing independent MyBatis ClickHouse session pattern. Keep `ReportDataSupportImpl` as the adapter: selected PlanReportNext methods call CK, while filters and unrelated planning flows continue to use existing mappers. Preserve all API request and response contracts.

**Tech Stack:** Java, Spring Boot, MyBatis XML, ClickHouse 22.3.2.1.

---

### Task 1: Add report ClickHouse session wiring

**Files:**
- Create: `src/main/java/com/cmbchina/infrastructure/report/dao/config/ReportClickHouseConfiguration.java`
- Modify: `src/main/resources/application*.yml` only if an existing config key must be added (reuse `app.monitor.clickhouse-*` keys by default)

- [ ] Reuse the monitor CK connection properties and independent-session pattern; parse only `clickhouse/ReportClickHouseMapper.xml` and expose `ReportClickHouseMapper`.
- [ ] Keep mapper XML in the existing `clickhouse` resource directory and do not change the TDsql mapper session.

### Task 2: Add CK mapper methods and SQL

**Files:**
- Create: `src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportClickHouseMapper.java`
- Create: `src/main/resources/clickhouse/ReportClickHouseMapper.xml`

- [ ] Map the statistical methods needed by summary, execution overview, branch page/rankings, manager drawer, skill drawer, and trend.
- [ ] Use `zhituo_skill_detail_all FINAL` in every CK table read; bind request values and use a fixed sort-key whitelist.
- [ ] Return existing `ReportStatisticsPo`/option/organization PO types to preserve domain conversion.
- [ ] Preserve independent distinct counts at each response scope; do not sum grouped distinct values for totals.

### Task 3: Route report data support calls

**Files:**
- Modify: `src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportDataSupportImpl.java`

- [ ] Route summary and execution-specific aggregate/page/ranking/trend/drawer queries to CK mapper.
- [ ] Keep `findFilterOrganizations`, `findFilterSkills`, and `findFilterLevels` on current MySQL/TDsql mappers.
- [ ] Keep planning and non-PlanReportNext flows on current `LegacyReportMapper` and `ReportStatisticsMapper`.
- [ ] Add scoped CK organization lookup only for execution drawers if needed; do not change shared planning lookup behavior.

### Task 4: Update interface documentation

**Files:**
- Modify: `docs/report-api.md`

- [ ] Update data-source and query implementation descriptions to identify the CK-backed endpoints and the unchanged filters candidate source.
- [ ] Keep API schemas and examples unchanged.
- [ ] Document the explicit `FINAL` table and known source-data limitations.

### Task 5: Verify implementation

**Files:**
- Inspect changed mapper/config/support Java and XML plus API documentation.

- [ ] Run project backend `verify`, Java compile, and architecture gate required by `AGENTS.md`.
- [ ] Validate mapper XML parsing and inspect each query for table/`FINAL`, parameter binding, and endpoint mapping.
- [ ] Report whether a live ClickHouse connection was available; do not claim runtime query validation without it.
