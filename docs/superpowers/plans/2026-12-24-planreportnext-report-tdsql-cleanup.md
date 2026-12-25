# PlanReportNext 报表废弃查询清理 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove obsolete report endpoints and their TDsql query chains while preserving every endpoint and filter query used by PlanReportNext.

**Architecture:** Delete the legacy planning coverage/details/sources and skill participation application paths, plus replaced standalone attention and branch rankings endpoints. Keep `/filters`, summary, execution APIs and the ClickHouse branch rankings query embedded in `/execution-branches`. Reduce MyBatis mapper interfaces/XML to the remaining live SQL and update the API contract.

**Tech Stack:** Java, Spring MVC, MyBatis XML, ClickHouse, Markdown.

---

## File map

- `src/main/java/com/cmbchina/adapter/report/web/ReportController.java`: remove obsolete HTTP mappings and injected coverage service.
- `src/main/java/com/cmbchina/application/report/api/PlanCoverageApplicationService.java`, `src/main/java/com/cmbchina/application/report/service/PlanCoverageApplicationServiceImpl.java`: delete obsolete planning endpoints implementation.
- `src/main/java/com/cmbchina/application/report/api/ExecutionReportApplicationService.java`, `src/main/java/com/cmbchina/application/report/service/ExecutionReportApplicationServiceImpl.java`: remove skill participation, standalone attention, and standalone rankings methods and imports; retain `bottomRows` through `/execution-branches`.
- `src/main/java/com/cmbchina/domain/report/support/ReportDataSupport.java` and `src/main/java/com/cmbchina/infrastructure/report/supportimpl/ReportDataSupportImpl.java`: remove obsolete legacy read methods and simplify aggregate signatures used by ClickHouse-only callers.
- `src/main/java/com/cmbchina/infrastructure/report/dao/mapper/LegacyReportMapper.java` and `src/main/resources/mapper/report/LegacyReportMapper.xml`: retain only the filter support queries still used by `/filters` (`filterPlanSkills`, `filterTaskSkills`, `filterLevels`, `filterOrganizations`).
- `src/main/java/com/cmbchina/infrastructure/report/dao/mapper/ReportStatisticsMapper.java` and `src/main/resources/mapper/report/ReportStatisticsMapper.xml`: retain only global filter skill lookup methods (`filterSkills`, `filterTaskSkills`).
- Remove obsolete DTO/model files referenced only by removed endpoints: plan coverage/details/source request/response/row types, skill participation request/response/row types, attention branch request/response/row types, `ReportPlan`, `ReportPlanPo`, and `ReportSkillCategoryPo` only if repository-wide references confirm they are unused.
- `docs/report-api.md`: remove contracts and historical current-API claims for deleted endpoints; preserve active `/filters`, summary and execution contracts.

## Task 1: Remove obsolete endpoint surface

**Files:** Controller, application interfaces/services and obsolete endpoint DTOs listed above.

- [ ] Remove the six mappings `/plan-coverage`, `/plan-coverage/details`, `/plan-sources`, `/skill-participation`, `/attention-branches`, and `/execution-branch-rankings` from `ReportController`.
- [ ] Remove the coverage service injection and obsolete method imports.
- [ ] Remove `PlanCoverageApplicationService` and its implementation.
- [x] Remove participation, attention, and standalone rankings methods from `ExecutionReportApplicationService` and its implementation, including participation-only sorting helpers/constants/imports. Keep the branch rankings mapper query used by `execution-branches` for topRows and bottomRows.
- [ ] Search all Java sources for the removed types/methods and delete only orphan DTO/model/PO/converter files confirmed unused.
- [ ] Run `rg -n 'plan-coverage|plan-sources|skill-participation|attention-branches|participation\(' src/main/java` and inspect that remaining matches are none for removed routes/services.

## Task 2: Reduce report data support and TDsql mappers

**Files:** `ReportDataSupport.java`, `ReportDataSupportImpl.java`, both report mapper interfaces and XML files.

- [ ] Remove `participation`, `findPlans`, `findSkillCategories`, and old query paths only used by deleted planning/participation features.
- [ ] Change `aggregates(query, dimension, planOnly, executedOnly)` to `aggregates(query, dimension)` and always dispatch to `ReportClickHouseMapper.aggregateStats(query, dimension, true)`; update active trend and overview callers.
- [ ] Change `aggregateOptions(query, dimension, planOnly, executedOnly)` to the ClickHouse-only signature and retain its active manager-skill caller.
- [ ] Keep `/filters` dependencies: organization candidates and levels from `LegacyReportMapper`; global skill options from `ReportStatisticsMapper.filterSkills`; scoped skill options via `LegacyReportMapper.filterPlanSkills` and `ReportStatisticsMapper.filterTaskSkills`.
- [ ] Remove all unreferenced TDsql mapper declarations and XML SQL, leaving only those filter queries.
- [ ] Parse both mapper XML files as XML and search for every mapper statement id to confirm the interface and XML ids align.

## Task 3: Synchronize API documentation

**File:** `docs/report-api.md`.

- [ ] Delete sections for `/plan-coverage`, `/plan-coverage/details`, `/plan-sources`, `/skill-participation`, and `/attention-branches`.
- [ ] Remove stale endpoint history that states removed routes are active; keep current execution task/click definitions and export contract.
- [ ] Verify every `@PostMapping` in `ReportController` has a matching API section and no deleted route remains in the active API list.

## Task 4: Verify the remaining active report paths

- [ ] Search PlanReportNext active endpoint IDs and confirm their Controller handlers remain: filters, summary, execution overview, execution branches (including rankings), managers, skills, trend and export.
- [ ] Run XML parsing for `LegacyReportMapper.xml`, `ReportStatisticsMapper.xml` and `ReportClickHouseMapper.xml`.
- [ ] Run backend quality gate `bash scripts/backend-gate.sh backend/` and changed-file Java verification `bash scripts/java-quality.sh verify --changed` when tools are available; run the Maven compile/test command required by the repository scripts.
- [ ] If the local Maven/JDK toolchain is unavailable, report the exact unavailable check and do not claim backend verification passed.
- [ ] Run `git diff --check` and review the final diff for unrelated changes.
