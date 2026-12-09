package com.cmbchina.infrastructure.monitor.dao.mapper;

import lombok.Getter;
import lombok.Setter;

/** 监控列表使用的名称记录。 */
@Getter
@Setter
public class MonitorNameRecord {
    private String id;
    private String name;
    private String url;
    private String ownerId;
    private String ownerName;
}
