package com.cmbchina.infrastructure.report.supportimpl;

import com.cmbchina.domain.report.model.ExecutionMetrics;
import com.cmbchina.domain.report.model.ContactTraceContact;
import com.cmbchina.domain.report.model.ContactTraceEvidence;
import com.cmbchina.domain.report.model.ContactTraceStatistics;
import com.cmbchina.domain.report.support.ContactTraceAccumulator;
import com.cmbchina.domain.report.support.ContactTraceDataSupport;
import com.google.common.collect.Maps;
import com.cmbchina.domain.report.model.ReportAggregate;
import com.cmbchina.domain.report.model.ReportBranchPage;
import com.cmbchina.domain.report.model.ReportDimension;
import com.cmbchina.domain.report.model.ReportOrganization;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.domain.report.model.ReportRelation;
import com.cmbchina.domain.report.model.ReportSkillOption;
import com.cmbchina.domain.report.model.ReportStatistics;
import com.cmbchina.domain.report.support.ExecutionCalculations;
import com.cmbchina.domain.report.support.ReportDataSupport;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 本地联调使用的确定性报表数据，按请求的日期范围与筛选条件即时生成，不读取数据库。 */
@Component
@ConditionalOnProperty(name = "app.report.mock-enabled", havingValue = "true")
public class ReportMockDataSupport implements ReportDataSupport, ContactTraceDataSupport {
    private static final String EMPTY = "";
    private static final String KEY_SEPARATOR = "|";
    private static final int RANKING_SIZE = 10;
    private static final String LEVEL_1 = "L1";
    private static final String LEVEL_2 = "L2";
    private static final String LEVEL_3 = "L3";

    private static final Branch SHANGHAI = new Branch("B01", "上海分行");
    private static final Branch BEIJING = new Branch("110", "北京分行");
    private static final Branch SHENZHEN = new Branch("B03", "深圳分行");
    private static final Branch HANGZHOU = new Branch("B04", "杭州分行");
    private static final Branch CHENGDU = new Branch("B05", "成都分行");

    private static final Org PUDONG = new Org(SHANGHAI, "B0101", "浦东支行");
    private static final Org XUHUI = new Org(SHANGHAI, "B0102", "徐汇支行");
    private static final Org JINGAN = new Org(SHANGHAI, "B0103", "静安支行");
    private static final Org CHAOYANG = new Org(BEIJING, "B0201", "朝阳支行");
    private static final Org HAIDIAN = new Org(BEIJING, "B0202", "海淀支行");
    private static final Org FUTIAN = new Org(SHENZHEN, "B0301", "福田支行");
    private static final Org NANSHAN = new Org(SHENZHEN, "B0302", "南山支行");
    private static final Org XIHU = new Org(HANGZHOU, "B0401", "西湖支行");
    private static final Org BINJIANG = new Org(HANGZHOU, "B0402", "滨江支行");
    private static final Org JINJIANG = new Org(CHENGDU, "B0501", "锦江支行");
    private static final Org GAOXIN = new Org(CHENGDU, "B0502", "高新支行");
    private static final Org CHENGHUA = new Org(CHENGDU, "B0503", "成华支行");

    private static final List<Org> ORGS = ImmutableList.of(PUDONG, XUHUI, JINGAN, CHAOYANG, HAIDIAN, FUTIAN, NANSHAN, XIHU, BINJIANG, JINJIANG,
            GAOXIN, CHENGHUA);

    private static final Skill WEALTH = new Skill("S01", "财富规划");
    private static final Skill FUND = new Skill("S02", "基金定投");
    private static final Skill INSURANCE = new Skill("S03", "保险保障");
    private static final Skill ALLOCATION = new Skill("S04", "资产配置");
    private static final Skill PENSION = new Skill("S05", "养老规划");
    private static final Skill EDUCATION = new Skill("S06", "子女教育");

    private static final List<Skill> SKILLS = ImmutableList.of(WEALTH, FUND, INSURANCE, ALLOCATION, PENSION, EDUCATION);

    private static final List<Manager> MANAGERS = ImmutableList.of(new Manager("M001", "张伟", LEVEL_2, PUDONG, ImmutableList.of(WEALTH, FUND)),
            new Manager("M002", "李娜", LEVEL_1, PUDONG, ImmutableList.of(FUND, INSURANCE)),
            new Manager("M003", "王强", LEVEL_3, XUHUI, ImmutableList.of(WEALTH, ALLOCATION)),
            new Manager("M004", "刘洋", LEVEL_2, XUHUI, ImmutableList.of(INSURANCE, ALLOCATION, PENSION)),
            new Manager("M005", "陈静", LEVEL_1, JINGAN, ImmutableList.of(WEALTH)),
            new Manager("M006", "赵磊", LEVEL_2, JINGAN, ImmutableList.of(PENSION, EDUCATION)),
            new Manager("M007", "孙悦", LEVEL_2, CHAOYANG, ImmutableList.of(WEALTH, FUND)),
            new Manager("M008", "周涛", LEVEL_3, CHAOYANG, ImmutableList.of(INSURANCE, ALLOCATION)),
            new Manager("M009", "吴敏", LEVEL_1, HAIDIAN, ImmutableList.of(PENSION)),
            new Manager("M010", "郑凯", LEVEL_2, HAIDIAN, ImmutableList.of(WEALTH, EDUCATION)),
            new Manager("M011", "何欣", LEVEL_2, FUTIAN, ImmutableList.of(WEALTH, ALLOCATION)),
            new Manager("M012", "高远", LEVEL_1, FUTIAN, ImmutableList.of(PENSION, EDUCATION)),
            new Manager("M013", "林霞", LEVEL_3, NANSHAN, ImmutableList.of(FUND)),
            new Manager("M014", "苏航", LEVEL_2, NANSHAN, ImmutableList.of(INSURANCE, ALLOCATION, WEALTH)),
            new Manager("M015", "顾盼", LEVEL_1, XIHU, ImmutableList.of(PENSION)),
            new Manager("M016", "许洋", LEVEL_2, XIHU, ImmutableList.of(WEALTH, FUND)),
            new Manager("M017", "邓超", LEVEL_3, BINJIANG, ImmutableList.of(INSURANCE)),
            new Manager("M018", "曾丽", LEVEL_2, BINJIANG, ImmutableList.of(ALLOCATION, EDUCATION)),
            new Manager("M019", "彭博", LEVEL_1, JINJIANG, ImmutableList.of(WEALTH, PENSION)),
            new Manager("M020", "韩梅", LEVEL_2, JINJIANG, ImmutableList.of(FUND, INSURANCE)),
            new Manager("M021", "罗浩", LEVEL_3, GAOXIN, ImmutableList.of(ALLOCATION, EDUCATION)),
            new Manager("M022", "崔颖", LEVEL_2, GAOXIN, ImmutableList.of(WEALTH, PENSION)),
            new Manager("M023", "唐宁", LEVEL_1, CHENGHUA, ImmutableList.of(FUND)),
            new Manager("M024", "方圆", LEVEL_2, CHENGHUA, ImmutableList.of(INSURANCE, ALLOCATION)));

    @Override
    public Map<String, List<String>> skillGroups() {
        Map<String, List<String>> groups = Maps.newLinkedHashMap();
        groups.put("1", ImmutableList.of(INSURANCE.id, PENSION.id));
        groups.put("2", ImmutableList.of(WEALTH.id, ALLOCATION.id));
        return groups;
    }

    /** 接触链路使用同一机构与经理集合，技能在模拟配置组内筛选，不访问数据库。 */
    @Override
    public ContactTraceStatistics trace(ReportQuery query) {
        ContactTraceAccumulator accumulator = new ContactTraceAccumulator();
        Map<String, List<String>> groups = skillGroups();
        Map<String, List<String>> selectedGroups = ContactTraceAccumulator.selectGroups(groups, query.getInsuranceSkillIds(),
                query.getCustomerUpgradeSkillIds());
        for (Manager manager : MANAGERS) {
            if (!matchesQuery(query, manager)) {
                continue;
            }
            for (LocalDate day = query.getStartDate(); !day.isAfter(query.getEndDate()); day = day.plusDays(1)) {
                for (String category : groups.keySet()) {
                    mockTraceContacts(accumulator, manager, day, category, selectedGroups.get(category));
                }
            }
        }
        return accumulator.result(groups);
    }

    private static void mockTraceContacts(ContactTraceAccumulator accumulator, Manager manager, LocalDate day, String category, List<String> skills) {
        Random random = new Random(seed(manager.sapId, "contact-" + category, day.toEpochDay()));
        int count = 16 + random.nextInt(17);
        int shift = (int) Math.floorMod(day.toEpochDay(), 48);
        List<String> configuredSkills = "1".equals(category)
                ? ImmutableList.of(INSURANCE.id, PENSION.id)
                : ImmutableList.of(WEALTH.id, ALLOCATION.id);
        for (int index = 0; index < count; index++) {
            String customer = "MOCK_CONTACT_" + manager.sapId + "_" + ((index + shift) % 48);
            ContactTraceContact contact = ContactTraceContact.builder().custUid(customer).sapId(manager.sapId).category(category)
                    .contactTime(day.atTime(10, 0).plusMinutes(index)).build();
            int kind = random.nextInt(4);
            ContactTraceEvidence evidence = ContactTraceEvidence.builder().custUid(customer).sapId(manager.sapId).covered(kind != 3)
                    .clickTime(kind == 0 ? day.atTime(9, 0) : kind == 2 ? contact.getContactTime().plusMinutes(1) : null).build();
            String skill = configuredSkills.get(index % configuredSkills.size());
            accumulator.accept(contact, skills.contains(skill) ? evidence : null);
        }
    }

    /** 返回固定维度的模拟汇总。 */
    @Override
    public List<ReportAggregate> aggregates(ReportQuery query, ReportDimension dimension) {
        return dimensionRows(query, dimension, true);
    }

    /** 并行读取多个维度；TOTAL 的行为计数由 includeTotalActions 控制。 */
    @Override
    public Map<ReportDimension, List<ReportAggregate>> aggregateDimensions(ReportQuery query, List<ReportDimension> dimensions,
            boolean includeTotalActions) {
        Map<ReportDimension, List<ReportAggregate>> result = new TreeMap<>();
        for (ReportDimension dimension : dimensions) {
            result.put(dimension, dimensionRows(query, dimension, includeTotalActions || dimension != ReportDimension.TOTAL));
        }
        return result;
    }

    /** 返回分组选项，客户经理技能选项按 sapId 与技能分组。 */
    @Override
    public List<ReportAggregate> aggregateOptions(ReportQuery query, ReportDimension dimension) {
        return dimensionRows(query, dimension, false);
    }

    /** 返回顶部统计。 */
    @Override
    public ReportStatistics summarize(ReportQuery query) {
        return metrics(facts(query), true).getStatistics();
    }

    /** 返回支行分页、查看率高榜与低榜。 */
    @Override
    public ReportBranchPage branchPage(ReportQuery query, String sortKey, String sortDir, int pageNo, int pageSize, boolean includeRankings) {
        List<ReportAggregate> rows = dimensionRows(query, ReportDimension.BRANCH, true);
        rows.sort(branchComparator(sortKey, sortDir));
        long offset = (long) (pageNo - 1) * pageSize;
        List<ReportAggregate> page = offset >= rows.size()
                ? Lists.newArrayList()
                : Lists.newArrayList(rows.subList((int) offset, Math.min(rows.size(), (int) offset + pageSize)));
        List<ReportAggregate> topRows = includeRankings ? rankings(rows, true) : Lists.newArrayList();
        List<ReportAggregate> bottomRows = includeRankings ? rankings(rows, false) : Lists.newArrayList();
        return ReportBranchPage.builder().total(rows.size()).rows(page).topRows(topRows).bottomRows(bottomRows).build();
    }

    /** 返回复制的机构选项。 */
    @Override
    public List<ReportOrganization> findFilterOrganizations() {
        return ORGS.stream()
                .map(org -> ReportOrganization.builder().bbkId(org.branch.id).bbkName(org.branch.name).orgId(org.id).orgName(org.name).build())
                .collect(Collectors.toList());
    }

    /** 按机构返回技能选项；未选机构时返回全部技能。 */
    @Override
    public List<ReportSkillOption> findFilterSkills(String bbkId, String orgId) {
        Set<String> ids = new HashSet<>();
        if (bbkId == null && orgId == null) {
            for (Skill skill : SKILLS) {
                ids.add(skill.id);
            }
        } else {
            for (Manager manager : MANAGERS) {
                if (matchesOrganization(manager.org, bbkId, orgId)) {
                    for (Skill skill : manager.skills) {
                        ids.add(skill.id);
                    }
                }
            }
        }
        return SKILLS.stream().filter(skill -> ids.contains(skill.id)).map(skill -> ReportSkillOption.builder().id(skill.id).name(skill.name).build())
                .collect(Collectors.toList());
    }

    /** 返回全部等级选项。 */
    @Override
    public List<String> findFilterLevels() {
        return MANAGERS.stream().map(manager -> manager.level).distinct().sorted().collect(Collectors.toList());
    }

    /** 返回下钻机构的展示名称。 */
    @Override
    public ReportOrganization findOrganization(ReportQuery query) {
        for (Org org : ORGS) {
            if (org.id.equals(query.getOrgId())) {
                String bbkId = query.getBbkId() == null ? org.branch.id : query.getBbkId();
                return ReportOrganization.builder().bbkId(bbkId).bbkName(org.branch.name).orgId(org.id).orgName(org.name).build();
            }
        }
        return ReportOrganization.builder().bbkId(query.getBbkId()).orgId(query.getOrgId()).build();
    }

    private List<ReportAggregate> dimensionRows(ReportQuery query, ReportDimension dimension, boolean includeActions) {
        List<Fact> facts = facts(query);
        if (dimension == ReportDimension.TOTAL) {
            ReportAggregate total = toAggregate(new GroupKey("TOTAL", EMPTY, null), emptyRelation(), facts, includeActions);
            return Lists.newArrayList(total);
        }
        Map<GroupKey, List<Fact>> grouped = new TreeMap<>();
        for (Fact fact : facts) {
            grouped.computeIfAbsent(groupKey(dimension, fact), ignored -> Lists.newArrayList()).add(fact);
        }
        List<ReportAggregate> rows = Lists.newArrayListWithCapacity(grouped.size());
        for (Map.Entry<GroupKey, List<Fact>> entry : grouped.entrySet()) {
            List<Fact> group = entry.getValue();
            rows.add(toAggregate(entry.getKey(), relation(dimension, group.get(0)), group, includeActions));
        }
        return rows;
    }

    private List<Fact> facts(ReportQuery query) {
        List<Fact> facts = Lists.newArrayList();
        List<String> skillIds = query.getSkillIds();
        for (Manager manager : MANAGERS) {
            if (!matchesQuery(query, manager)) {
                continue;
            }
            for (Skill skill : manager.skills) {
                if (!skillIds.isEmpty() && !skillIds.contains(skill.id)) {
                    continue;
                }
                for (LocalDate day = query.getStartDate(); !day.isAfter(query.getEndDate()); day = day.plusDays(1)) {
                    facts.add(fact(manager, skill, day));
                }
            }
        }
        return facts;
    }

    private static boolean matchesQuery(ReportQuery query, Manager manager) {
        if (query.getBbkId() != null && !query.getBbkId().equals(manager.org.branch.id)) {
            return false;
        }
        if (query.getOrgId() != null && !query.getOrgId().equals(manager.org.id)) {
            return false;
        }
        return query.getLevel() == null || query.getLevel().equals(manager.level);
    }

    private static boolean matchesOrganization(Org org, String bbkId, String orgId) {
        if (bbkId != null && !bbkId.equals(org.branch.id)) {
            return false;
        }
        return orgId == null || orgId.equals(org.id);
    }

    private static GroupKey groupKey(ReportDimension dimension, Fact fact) {
        GroupKey key;
        if (dimension == ReportDimension.DAY) {
            key = new GroupKey(fact.day.toString(), EMPTY, fact.day);
        } else if (dimension == ReportDimension.BRANCH) {
            key = new GroupKey(fact.manager.org.branch.id, fact.manager.org.id, null);
        } else if (dimension == ReportDimension.BANK) {
            key = new GroupKey(fact.manager.org.branch.id, EMPTY, null);
        } else if (dimension == ReportDimension.SKILL) {
            key = new GroupKey(fact.skill.id, EMPTY, null);
        } else if (dimension == ReportDimension.MANAGER) {
            key = new GroupKey(fact.manager.sapId, EMPTY, null);
        } else {
            key = extendedGroupKey(dimension, fact);
        }
        return key;
    }

    private static GroupKey extendedGroupKey(ReportDimension dimension, Fact fact) {
        GroupKey key;
        if (dimension == ReportDimension.MANAGER_SKILL) {
            key = new GroupKey(fact.manager.sapId, fact.skill.id, null);
        } else if (dimension == ReportDimension.PLAN) {
            key = new GroupKey(planId(fact.manager), EMPTY, null);
        } else if (dimension == ReportDimension.PLAN_SKILL) {
            key = new GroupKey(planId(fact.manager), fact.skill.id, null);
        } else if (dimension == ReportDimension.EXPORT_SKILL) {
            key = new GroupKey(orgKey(fact.manager.org) + KEY_SEPARATOR + fact.skill.id, EMPTY, null);
        } else if (dimension == ReportDimension.EXPORT_MANAGER) {
            key = new GroupKey(managerKey(fact.manager), EMPTY, null);
        } else if (dimension == ReportDimension.EXPORT_MANAGER_SKILL) {
            key = new GroupKey(managerKey(fact.manager), fact.skill.id, null);
        } else {
            key = new GroupKey("TOTAL", EMPTY, null);
        }
        return key;
    }

    private static ReportRelation relation(ReportDimension dimension, Fact fact) {
        ReportRelation relation;
        if (dimension == ReportDimension.BRANCH) {
            relation = orgRelation(fact);
        } else if (dimension == ReportDimension.BANK) {
            relation = ReportRelation.builder().bbkId(fact.manager.org.branch.id).bbkName(fact.manager.org.branch.name).build();
        } else if (dimension == ReportDimension.SKILL) {
            relation = skillRelation(fact);
        } else if (dimension == ReportDimension.MANAGER || dimension == ReportDimension.PLAN) {
            relation = managerRelation(fact, null);
        } else {
            relation = extendedRelation(dimension, fact);
        }
        return relation;
    }

    private static ReportRelation extendedRelation(ReportDimension dimension, Fact fact) {
        ReportRelation relation;
        if (dimension == ReportDimension.MANAGER_SKILL || dimension == ReportDimension.PLAN_SKILL) {
            relation = managerRelation(fact, fact.skill);
        } else if (dimension == ReportDimension.EXPORT_SKILL) {
            relation = ReportRelation.builder().bbkId(fact.manager.org.branch.id).bbkName(fact.manager.org.branch.name).orgId(fact.manager.org.id)
                    .orgName(fact.manager.org.name).skillId(fact.skill.id).skillName(fact.skill.name).build();
        } else if (dimension == ReportDimension.EXPORT_MANAGER) {
            relation = managerRelation(fact, null);
        } else if (dimension == ReportDimension.EXPORT_MANAGER_SKILL) {
            relation = managerRelation(fact, fact.skill);
        } else {
            relation = emptyRelation();
        }
        return relation;
    }

    private static ReportRelation emptyRelation() {
        return ReportRelation.builder().build();
    }

    private static ReportRelation orgRelation(Fact fact) {
        return ReportRelation.builder().bbkId(fact.manager.org.branch.id).bbkName(fact.manager.org.branch.name).orgId(fact.manager.org.id)
                .orgName(fact.manager.org.name).build();
    }

    private static ReportRelation skillRelation(Fact fact) {
        return ReportRelation.builder().skillId(fact.skill.id).skillName(fact.skill.name).build();
    }

    private static ReportRelation managerRelation(Fact fact, Skill skill) {
        return ReportRelation.builder().bbkId(fact.manager.org.branch.id).bbkName(fact.manager.org.branch.name).orgId(fact.manager.org.id)
                .orgName(fact.manager.org.name).sapId(fact.manager.sapId).userName(fact.manager.name).level(fact.manager.level)
                .planId(planId(fact.manager)).skillId(skill == null ? null : skill.id).skillName(skill == null ? null : skill.name).build();
    }

    private static ReportAggregate toAggregate(GroupKey key, ReportRelation relation, List<Fact> facts, boolean includeActions) {
        return ReportAggregate.builder().key(key.key).secondKey(key.secondKey).day(key.day).relation(relation).metrics(metrics(facts, includeActions))
                .build();
    }

    private static ExecutionMetrics metrics(List<Fact> facts, boolean includeActions) {
        long tasks = 0;
        long recommended = 0;
        long viewed = 0;
        long insight = 0;
        long call = 0;
        long action = 0;
        long contacted = 0;
        long viewClicks = 0;
        long insightClicks = 0;
        long callClicks = 0;
        Set<String> plans = new HashSet<>();
        Set<String> skills = new HashSet<>();
        Set<String> users = new HashSet<>();
        Set<String> orgs = new HashSet<>();
        for (Fact fact : facts) {
            tasks += fact.tasks;
            recommended += fact.recommended;
            plans.add(planId(fact.manager));
            skills.add(fact.skill.id);
            users.add(fact.manager.sapId);
            orgs.add(fact.manager.org.id);
            if (includeActions) {
                viewed += fact.viewed;
                insight += fact.insight;
                call += fact.call;
                action += fact.action;
                contacted += fact.contacted;
                viewClicks += fact.viewClicks;
                insightClicks += fact.insightClicks;
                callClicks += fact.callClicks;
            }
        }
        ReportStatistics statistics = ReportStatistics.builder().planCount(plans.size()).skillCount(skills.size()).taskCount(tasks)
                .recommendedCustomerCount(recommended).viewedCustomerCount(viewed).contactedCustomerCount(contacted).userCount(users.size())
                .coveredSubBranchCount(orgs.size()).build();
        return ExecutionMetrics.builder().statistics(statistics).actionCustomerCount(action).insightCustomerCount(insight).callCustomerCount(call)
                .viewClickCount(viewClicks).insightClickCount(insightClicks).callClickCount(callClicks).build();
    }

    private static Fact fact(Manager manager, Skill skill, LocalDate day) {
        Random random = new Random(seed(manager.sapId, skill.id, day.toEpochDay()));
        long tasks = 6 + random.nextInt(20);
        long recommended = tasks * (2 + random.nextInt(3));
        long viewed = Math.round(recommended * (0.20 + random.nextDouble() * 0.40));
        long insight = Math.round(recommended * (0.08 + random.nextDouble() * 0.30));
        long call = Math.round(recommended * (0.03 + random.nextDouble() * 0.22));
        long action = Math.min(recommended, viewed + insight + call);
        long contacted = Math.round(action * (0.15 + random.nextDouble() * 0.45));
        return new Fact(manager, skill, day, tasks, recommended, viewed, insight, call, action, contacted, clicks(viewed, random),
                clicks(insight, random), clicks(call, random));
    }

    private static long clicks(long customers, Random random) {
        return customers + random.nextInt((int) Math.max(1L, customers / 3 + 1));
    }

    private static long seed(String sapId, String skillId, long epochDay) {
        long hash = epochDay * 1000003L;
        for (int index = 0; index < sapId.length(); index++) {
            hash = hash * 31 + sapId.charAt(index);
        }
        for (int index = 0; index < skillId.length(); index++) {
            hash = hash * 31 + skillId.charAt(index);
        }
        return hash;
    }

    private static String planId(Manager manager) {
        return "PLAN-" + manager.sapId;
    }

    private static String orgKey(Org org) {
        return org.branch.id + KEY_SEPARATOR + org.id;
    }

    private static String managerKey(Manager manager) {
        return orgKey(manager.org) + KEY_SEPARATOR + manager.sapId;
    }

    private static Comparator<ReportAggregate> branchComparator(String sortKey, String sortDir) {
        boolean descending = !"asc".equals(sortDir);
        return keyComparator(sortKey, descending).thenComparing(row -> row.getRelation().getBbkId())
                .thenComparing(row -> row.getRelation().getOrgId());
    }

    private static Comparator<ReportAggregate> keyComparator(String sortKey, boolean descending) {
        if ("skillCount".equals(sortKey)) {
            return longComparator(descending, row -> row.getMetrics().getStatistics().getSkillCount());
        }
        if ("taskCount".equals(sortKey)) {
            return longComparator(descending, row -> row.getMetrics().getStatistics().getTaskCount());
        }
        if ("recommendedCustomerCount".equals(sortKey)) {
            return longComparator(descending, row -> row.getMetrics().getStatistics().getRecommendedCustomerCount());
        }
        if ("insightRate".equals(sortKey)) {
            return rateComparator(descending, row -> row.getMetrics().getInsightCustomerCount());
        }
        if ("callRate".equals(sortKey)) {
            return rateComparator(descending, row -> row.getMetrics().getCallCustomerCount());
        }
        if ("contactRate".equals(sortKey)) {
            return rateComparator(descending, row -> row.getMetrics().getStatistics().getContactedCustomerCount());
        }
        return rateComparator(descending, row -> row.getMetrics().getStatistics().getViewedCustomerCount());
    }

    private static Comparator<ReportAggregate> longComparator(boolean descending, ToLongFunction<ReportAggregate> getter) {
        Comparator<ReportAggregate> comparator = Comparator.comparingLong(getter);
        return descending ? comparator.reversed() : comparator;
    }

    private static Comparator<ReportAggregate> rateComparator(boolean descending, ToLongFunction<ReportAggregate> numerator) {
        return (left, right) -> {
            long leftTotal = recommended(left);
            long rightTotal = recommended(right);
            int zeroOrder = Integer.compare(leftTotal == 0 ? 1 : 0, rightTotal == 0 ? 1 : 0);
            if (zeroOrder != 0 || leftTotal == 0) {
                return zeroOrder;
            }
            int comparison = ExecutionCalculations.compare(numerator.applyAsLong(left), leftTotal, numerator.applyAsLong(right), rightTotal);
            return descending ? -comparison : comparison;
        };
    }

    private static List<ReportAggregate> rankings(List<ReportAggregate> rows, boolean top) {
        return rows.stream().filter(row -> recommended(row) > 0).sorted(rankingComparator(top)).limit(RANKING_SIZE).collect(Collectors.toList());
    }

    private static Comparator<ReportAggregate> rankingComparator(boolean top) {
        Comparator<ReportAggregate> rate = rateComparator(top, row -> row.getMetrics().getStatistics().getViewedCustomerCount());
        return rate
                .thenComparing(
                        Comparator.comparingLong((ReportAggregate row) -> row.getMetrics().getStatistics().getRecommendedCustomerCount()).reversed())
                .thenComparing(row -> row.getRelation().getBbkId()).thenComparing(row -> row.getRelation().getOrgId());
    }

    private static long recommended(ReportAggregate row) {
        return row.getMetrics().getStatistics().getRecommendedCustomerCount();
    }

    /** 一个分支行。 */
    private static final class Branch {
        private final String id;
        private final String name;

        private Branch(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** 一个支行。 */
    private static final class Org {
        private final Branch branch;
        private final String id;
        private final String name;

        private Org(Branch branch, String id, String name) {
            this.branch = branch;
            this.id = id;
            this.name = name;
        }
    }

    /** 一个技能。 */
    private static final class Skill {
        private final String id;
        private final String name;

        private Skill(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** 一个客户经理及可办理技能。 */
    private static final class Manager {
        private final String sapId;
        private final String name;
        private final String level;
        private final Org org;
        private final List<Skill> skills;

        private Manager(String sapId, String name, String level, Org org, List<Skill> skills) {
            this.sapId = sapId;
            this.name = name;
            this.level = level;
            this.org = org;
            this.skills = skills;
        }
    }

    /** 单个客户经理在单个技能、单个日期的模拟明细。 */
    private static final class Fact {
        private final Manager manager;
        private final Skill skill;
        private final LocalDate day;
        private final long tasks;
        private final long recommended;
        private final long viewed;
        private final long insight;
        private final long call;
        private final long action;
        private final long contacted;
        private final long viewClicks;
        private final long insightClicks;
        private final long callClicks;

        private Fact(Manager manager, Skill skill, LocalDate day, long tasks, long recommended, long viewed, long insight, long call, long action,
                long contacted, long viewClicks, long insightClicks, long callClicks) {
            this.manager = manager;
            this.skill = skill;
            this.day = day;
            this.tasks = tasks;
            this.recommended = recommended;
            this.viewed = viewed;
            this.insight = insight;
            this.call = call;
            this.action = action;
            this.contacted = contacted;
            this.viewClicks = viewClicks;
            this.insightClicks = insightClicks;
            this.callClicks = callClicks;
        }
    }

    /** 分组键，按接口约定排序。 */
    private static final class GroupKey implements Comparable<GroupKey> {
        private final String key;
        private final String secondKey;
        private final LocalDate day;

        private GroupKey(String key, String secondKey, LocalDate day) {
            this.key = key;
            this.secondKey = secondKey;
            this.day = day;
        }

        @Override
        public int compareTo(GroupKey other) {
            int result = key.compareTo(other.key);
            return result != 0 ? result : secondKey.compareTo(other.secondKey);
        }
    }
}
