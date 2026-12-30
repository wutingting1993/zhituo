package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.infrastructure.monitor.dao.po.RuntimeAnchor;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeWindow;
import java.util.List;

/** 固定副本上的本地表读写，禁止经过随机负载均衡。 */
public interface RuntimeRefreshMapper {
    List<String> changes(RuntimeWindow window);

    List<RuntimeAnchor> anchors(RuntimeWindow window);

    void tasks(RuntimeWindow window);

    void modules(RuntimeWindow window);

    void chains(RuntimeWindow window);

    void expireTasks(RuntimeWindow window);

    void expireModules(RuntimeWindow window);

    void expireChains(RuntimeWindow window);

    long inconsistent(RuntimeWindow window);
}
