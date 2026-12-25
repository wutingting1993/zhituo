package com.cmbchina.domain.report.model;

import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

/** 同日同客户、经理与备注分类的最晚接触，用于判断是否存在点击后的接触。 */
@Getter
@Builder
public class ContactTraceContact {
    private String custUid;
    private String sapId;
    private String category;
    private LocalDateTime contactTime;
}
