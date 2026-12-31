package com.cmbchina.infrastructure.monitor.dao.mapper;

import com.cmbchina.infrastructure.monitor.dao.po.RuntimeAnchor;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeWindow;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeShard;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 固定副本上的本地表读写，禁止经过随机负载均衡。 */
public interface RuntimeRefreshMapper {
    List<RuntimeShard> shards(@Param("cluster") String cluster);

    int localShard(@Param("cluster") String cluster);

    String initialTime();

    List<String> changes(RuntimeWindow window);

    List<RuntimeAnchor> anchors(RuntimeWindow window);

    void tasks(RuntimeWindow window);

    void modules(RuntimeWindow window);

    void chains(RuntimeWindow window);

    void batchCalls(RuntimeWindow window);

    void expireCalls(RuntimeWindow window);

    void executions(RuntimeWindow window);

    void interfaceMetrics(RuntimeWindow window);

    void interfaceCoverage(RuntimeWindow window);

    void batchMinutes(RuntimeWindow window);

    void batchCoverage(RuntimeWindow window);

    long inconsistentMinutes(RuntimeWindow window);

    void expireTasks(RuntimeWindow window);

    void expireModules(RuntimeWindow window);

    void expireChains(RuntimeWindow window);

    long inconsistent(RuntimeWindow window);
}
