package com.cmbchina.infrastructure.report.supportimpl;

import com.cmbchina.domain.report.model.ContactTraceContact;
import com.cmbchina.domain.report.model.ContactTraceEvidence;
import com.cmbchina.domain.report.model.ContactTraceStatistics;
import com.cmbchina.domain.report.model.ReportQuery;
import com.cmbchina.domain.report.support.ContactTraceAccumulator;
import com.cmbchina.domain.report.support.ContactTraceDataSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.report.dao.mapper.ContactTraceMapper;
import com.cmbchina.infrastructure.report.dao.po.ContactTraceContactPo;
import com.cmbchina.infrastructure.report.dao.po.ContactTraceEvidencePo;
import com.cmbchina.infrastructure.report.dao.po.ContactTraceSkillQueryPo;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 每日分别读取接触、推荐与点击；两组技能共用查询结果，在内存完成匹配。 */
@Component
@ConditionalOnProperty(name = "app.report.mock-enabled", havingValue = "false", matchIfMissing = true)
public class ContactTraceDataSupportImpl implements ContactTraceDataSupport {
    private static final int MAX_CONTACTS = 200000;
    private static final int MAX_EVIDENCE_ROWS = MAX_CONTACTS * 2;
    @Autowired
    private ContactTraceMapper mapper;
    @Value("${app.report.contact-trace.insurance-skill-ids:xxx}")
    private String insuranceSkills;
    @Value("${app.report.contact-trace.customer-upgrade-skill-ids:xxx}")
    private String upgradeSkills;
    private final Map<String, List<String>> groups = Maps.newLinkedHashMap();

    /** 初始化两个业务分类对应的技能组。 */
    @PostConstruct
    public void initialize() {
        groups.put("1", skills(insuranceSkills));
        groups.put("2", skills(upgradeSkills));
    }

    private List<String> skills(String value) {
        return Arrays.stream(value.split(",")).map(String::trim).filter(skill -> !skill.isEmpty()).distinct().collect(Collectors.toList());
    }

    @Override
    public Map<String, List<String>> skillGroups() {
        Map<String, List<String>> result = Maps.newLinkedHashMap();
        groups.forEach((category, skills) -> result.put(category, Lists.newArrayList(skills)));
        return result;
    }

    @Override
    public ContactTraceStatistics trace(ReportQuery query) {
        Map<String, List<String>> selectedGroups = ContactTraceAccumulator.selectGroups(groups, query.getInsuranceSkillIds(),
                query.getCustomerUpgradeSkillIds());
        ContactTraceAccumulator accumulator = new ContactTraceAccumulator();
        int processed = 0;
        LocalDate day = query.getStartDate();
        while (!day.isAfter(query.getEndDate())) {
            List<ContactTraceContact> contacts = mapper.contacts(query, day, MAX_CONTACTS - processed + 1).stream().map(this::contact)
                    .collect(Collectors.toList());
            processed += contacts.size();
            if (processed > MAX_CONTACTS) {
                throw tooManyRows("接触数据量较大，请缩小日期或机构范围后重试");
            }
            Map<List<String>, ContactTraceEvidence> evidence = evidence(contacts, day, selectedGroups);
            for (ContactTraceContact contact : contacts) {
                accumulator.accept(contact, evidence.get(key(contact)));
            }
            day = day.plusDays(1);
        }
        return accumulator.result(groups);
    }

    private ContactTraceContact contact(ContactTraceContactPo row) {
        return ContactTraceContact.builder().custUid(row.getCustUid()).sapId(row.getSapId()).category(row.getCategory())
                .contactTime(row.getContactTime()).build();
    }

    private Map<List<String>, ContactTraceEvidence> evidence(List<ContactTraceContact> contacts, LocalDate day,
            Map<String, List<String>> selectedGroups) {
        Map<List<String>, ContactTraceEvidence> result = Maps.newHashMap();
        Set<List<String>> keys = Sets.newHashSet();
        Set<String> managers = Sets.newHashSet();
        for (ContactTraceContact contact : contacts) {
            List<String> skills = selectedGroups.get(contact.getCategory());
            if (skills != null && ContactTraceAccumulator.configured(skills) && !contact.getSapId().isEmpty()) {
                keys.add(key(contact));
                managers.add(contact.getSapId());
            }
        }
        if (keys.isEmpty()) {
            return result;
        }
        List<String> groupOne = activeSkills(selectedGroups, "1");
        List<String> groupTwo = activeSkills(selectedGroups, "2");
        Set<String> allSkills = Sets.newHashSet(groupOne);
        allSkills.addAll(groupTwo);
        ContactTraceSkillQueryPo query = ContactTraceSkillQueryPo.builder().day(day).skillIds(Lists.newArrayList(allSkills))
                .groupOneSkillIds(groupOne).groupTwoSkillIds(groupTwo).managerIds(Lists.newArrayList(managers)).limit(MAX_EVIDENCE_ROWS + 1).build();
        mergeRows(result, mapper.recommendations(query), keys);
        mergeRows(result, mapper.clicks(query), keys);
        return result;
    }

    private List<String> activeSkills(Map<String, List<String>> selectedGroups, String category) {
        List<String> skills = selectedGroups.get(category);
        return ContactTraceAccumulator.configured(skills) ? skills : Lists.newArrayList();
    }

    private void mergeRows(Map<List<String>, ContactTraceEvidence> result, List<ContactTraceEvidencePo> rows, Set<List<String>> keys) {
        if (rows.size() > MAX_EVIDENCE_ROWS) {
            throw tooManyRows("当日技能证据量较大，请缩小机构或客户经理级别范围后重试");
        }
        for (ContactTraceEvidencePo row : rows) {
            List<String> key = Lists.newArrayList(row.getCategory(), row.getSapId(), row.getCustUid());
            if (keys.contains(key)) {
                ContactTraceEvidence value = ContactTraceEvidence.builder().sapId(row.getSapId()).custUid(row.getCustUid()).covered(row.isCovered())
                        .clickTime(row.getEarliestClickTime()).build();
                result.merge(key, value, this::mergeEvidence);
            }
        }
    }

    private ContactTraceEvidence mergeEvidence(ContactTraceEvidence left, ContactTraceEvidence right) {
        return ContactTraceEvidence.builder().sapId(left.getSapId()).custUid(left.getCustUid()).covered(left.isCovered() || right.isCovered())
                .clickTime(earliest(left.getClickTime(), right.getClickTime())).build();
    }

    private LocalDateTime earliest(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return right;
        }
        return right == null || left.isBefore(right) ? left : right;
    }

    private List<String> key(ContactTraceContact contact) {
        return Lists.newArrayList(contact.getCategory(), contact.getSapId(), contact.getCustUid());
    }

    private BusinessException tooManyRows(String message) {
        return new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), message, null);
    }
}
