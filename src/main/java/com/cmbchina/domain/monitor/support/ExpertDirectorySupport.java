package com.cmbchina.domain.monitor.support;

import com.cmbchina.domain.monitor.model.ExpertDirectory;

/** 读取外部专家服务的全量业务专家。 */
public interface ExpertDirectorySupport {

    /** 调用一次全量专家接口并返回本次请求使用的目录。 */
    ExpertDirectory load();
}
