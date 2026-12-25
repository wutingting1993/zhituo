package com.cmbchina.domain.report.support;

import com.cmbchina.domain.report.model.ContactTraceCategory;
import com.cmbchina.domain.report.model.ContactTraceContact;
import com.cmbchina.domain.report.model.ContactTraceEvidence;
import com.cmbchina.domain.report.model.ContactTraceStatistics;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 周期内客户按点击、覆盖、未覆盖优先级归类，不累加每日客户数。 */
public class ContactTraceAccumulator {
    private final Set<String> total = Sets.newHashSet();
    private final Set<String> unclassified = Sets.newHashSet();
    private final Map<String, Set<String>> contacts = Maps.newHashMap();
    private final Map<String, Set<String>> clicked = Maps.newHashMap();
    private final Map<String, Set<String>> covered = Maps.newHashMap();

    /** 累积一条接触及其同经理、同客户、同日技能证据。 */
    public void accept(ContactTraceContact contact, ContactTraceEvidence evidence) {
        String customer = contact.getCustUid();
        String category = contact.getCategory();
        total.add(customer);
        if (!"1".equals(category) && !"2".equals(category)) {
            unclassified.add(customer);
            return;
        }
        contacts.computeIfAbsent(category, key -> Sets.newHashSet()).add(customer);
        if (evidence == null) {
            return;
        }
        if (evidence.isCovered()) {
            covered.computeIfAbsent(category, key -> Sets.newHashSet()).add(customer);
        }
        if (evidence.getClickTime() != null && contact.getContactTime().isAfter(evidence.getClickTime())) {
            clicked.computeIfAbsent(category, key -> Sets.newHashSet()).add(customer);
        }
    }

    /** 按配置输出两组结果，尚未配置的技能组不返回伪造的未覆盖数量。 */
    public ContactTraceStatistics result(Map<String, List<String>> groups) {
        List<ContactTraceCategory> categories = Lists.newArrayList();
        for (String category : Lists.newArrayList("1", "2")) {
            List<String> skills = groups.get(category);
            boolean configured = configured(skills);
            Set<String> customers = contacts.getOrDefault(category, Sets.newHashSet());
            Set<String> clickedCustomers = clicked.getOrDefault(category, Sets.newHashSet());
            Set<String> coveredCustomers = Sets.newHashSet(covered.getOrDefault(category, Sets.newHashSet()));
            coveredCustomers.removeAll(clickedCustomers);
            categories.add(ContactTraceCategory.builder().category(category).skillIds(skills).configured(configured)
                    .contactCustomerCount(customers.size()).clickedCustomerCount(configured ? (long) clickedCustomers.size() : null)
                    .coveredWithoutClickCustomerCount(configured ? (long) coveredCustomers.size() : null)
                    .uncoveredCustomerCount(configured ? (long) customers.size() - clickedCustomers.size() - coveredCustomers.size() : null).build());
        }
        return ContactTraceStatistics.builder().totalCustomerCount(total.size()).unclassifiedCustomerCount(unclassified.size()).categories(categories)
                .build();
    }

    /** 占位值或空配置均不能用于判定客户未覆盖。 */
    public static boolean configured(List<String> skills) {
        return !skills.isEmpty() && skills.stream().allMatch(skill -> !"xxx".equals(skill) && !skill.isEmpty());
    }
}
