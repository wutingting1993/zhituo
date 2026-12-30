package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.infrastructure.monitor.dao.mapper.RuntimeCheckpointMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.RuntimeRefreshMapper;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeAnchor;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeCheckpoint;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeWindow;
import com.google.common.collect.Lists;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每个分片只在指定副本执行。写入结果不明时保留占用，避免跨副本重复分配锚点。 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.monitor.runtime-refresh-enabled", havingValue = "true")
public class RuntimeRefreshJob {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    @Autowired
    private RuntimeCheckpointMapper checkpoints;
    @Autowired
    private RuntimeRefreshMapper refresh;
    @Value("${app.monitor.runtime-shard}")
    private String shard;

    /** 一次最多追赶一小时，正常轮次留出一分钟入库延迟。 */
    @Scheduled(fixedDelay = 300000)
    public void run() {
        LocalDateTime ceiling = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).minusMinutes(1).withNano(0);
        for (int round = 0; round < 12; round++) {
            RuntimeCheckpoint state = checkpoints.load(shard);
            if (state == null) {
                throw new IllegalStateException("未初始化技能明细分片检查点");
            }
            LocalDateTime previous = state.getThroughTime();
            if (state.isRunning() || !previous.isBefore(ceiling) || checkpoints.claim(shard, state.getVersion()) != 1) {
                return;
            }
            LocalDateTime next = previous.plusMinutes(5);
            LocalDateTime until = next.isAfter(ceiling) ? ceiling : next;
            long version = state.getVersion() + 1;
            RuntimeWindow window = RuntimeWindow.builder().fromTime(TIME.format(previous.minusMinutes(2))).untilTime(TIME.format(until))
                    .version(version).cursor("").build();
            if (!recompute(window, previous)) {
                return;
            }
            if (checkpoints.finish(shard, version, until) != 1) {
                throw new IllegalStateException("技能明细分片写入权已变化，停止提交检查点");
            }
        }
    }

    private boolean recompute(RuntimeWindow window, LocalDateTime previous) {
        RuntimeWindow page = window;
        while (true) {
            List<String> ids;
            try {
                ids = refresh.changes(page);
            } catch (DataAccessException error) {
                // 发现阶段无在途写入，下轮沿用原检查点并领取新版本。
                checkpoints.finish(shard, window.getVersion(), previous);
                throw error;
            }
            for (List<String> batch : Lists.partition(ids, 500)) {
                RuntimeWindow scope = page.toBuilder().ids(batch).build();
                List<RuntimeAnchor> anchors = refresh.anchors(scope);
                if (anchors.size() != batch.size() || anchors.stream().anyMatch(row -> row.getDates() > 1 || row.getEvents() == 0)) {
                    throw new IllegalStateException("批次锚点冲突或原始数据缺失，停止刷新");
                }
                RuntimeWindow anchored = scope.toBuilder().anchors(anchors).build();
                writePage(anchored);
                if (refresh.inconsistent(anchored) != 0) {
                    checkpoints.finish(shard, window.getVersion(), previous);
                    return false;
                }
            }
            if (ids.size() < page.getPageSize()) {
                return true;
            }
            page = page.toBuilder().cursor(ids.get(ids.size() - 1)).build();
        }
    }

    private void writePage(RuntimeWindow page) {
        refresh.tasks(page);
        refresh.modules(page);
        refresh.chains(page);
        refresh.expireTasks(page);
        refresh.expireModules(page);
        refresh.expireChains(page);
    }
}
