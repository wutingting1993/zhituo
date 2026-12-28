package com.cmbchina.infrastructure.report.dao.po;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 接触追踪查询记录。 */
@Getter
@Setter
public class ContactTraceEvidencePo {
    private String custUid;
    private String sapId;
    private String category;
    private boolean covered;
    private LocalDateTime earliestClickTime;
}
