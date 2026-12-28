package com.cmbchina.domain.report.model;

import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

/** 技能组内客户和经理当日的推荐覆盖及最早点击证据。 */
@Getter
@Builder
public class ContactTraceEvidence {
    private String custUid;
    private String sapId;
    private boolean covered;
    private LocalDateTime clickTime;
}
