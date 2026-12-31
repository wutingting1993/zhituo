package com.cmbchina.infrastructure.monitor.supportimpl;

import com.cmbchina.domain.monitor.support.RuntimeRefreshSupport;
import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.monitor.dao.config.RuntimeCluster;
import com.cmbchina.infrastructure.monitor.dao.po.RuntimeShard;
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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** 每个分片只在指定副本执行。写入结果不明时保留占用，避免跨副本重复分配锚点。 */
@Component
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class RuntimeRefreshJob implements RuntimeRefreshSupport {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    @Autowired
    private RuntimeCheckpointMapper checkpoints;
    @Autowired
    private RuntimeCluster cluster;

    /** 同一次调用使用统一截止时间。失败分片不妨碍其他分片按各自进度提交。 */
    @Override
    public LocalDateTime refresh(LocalDateTime start, LocalDateTime end) {
        LocalDateTime ceiling = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).minusMinutes(1).withNano(0);
        LocalDateTime minimum = null;
        RuntimeException failure = null;
        List<String> failed = Lists.newArrayList();
        for (RuntimeShard target : cluster.discover()) {
            try {
                LocalDateTime through = runShard(target, start, end, ceiling);
                if (minimum == null || through.isBefore(minimum)) {
                    minimum = through;
                }
            } catch (BusinessException | DataAccessException error) {
                failed.add(Integer.toString(target.getShardNum()));
                if (failure == null) {
                    failure = error;
                } else {
                    failure.addSuppressed(error);
                }
            }
        }
        if (failure != null) {
            int code = failure instanceof BusinessException ? ((BusinessException) failure).getCode() : ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode();
            throw new BusinessException(code, "刷新失败的分片编号为 " + String.join(",", failed), failure);
        }
        return minimum;
    }

    private LocalDateTime runShard(RuntimeShard target, LocalDateTime start, LocalDateTime end, LocalDateTime ceiling) {
        String shard = target.getShardId();
        RuntimeRefreshMapper refresh = cluster.connect(target);
        if (checkpoints.load(shard) == null) {
            String initial = refresh.initialTime();
            if (initial == null) {
                throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "分片已有明细，请恢复原检查点", null);
            }
            checkpoints.initialize(shard, LocalDateTime.parse(initial, TIME));
        }
        if (start != null) {
            LocalDateTime cursor = start;
            LocalDateTime checkpoint;
            do {
                LocalDateTime midnight = cursor.toLocalDate().plusDays(1).atStartOfDay();
                LocalDateTime until = midnight.isAfter(end) ? end : midnight;
                checkpoint = execute(refresh, shard, load(shard), cursor, until, true);
                cursor = until;
            } while (cursor.isBefore(end));
            return checkpoint;
        }
        LocalDateTime committed;
        int remaining = 12;
        do {
            RuntimeCheckpoint state = load(shard);
            LocalDateTime previous = state.getThroughTime();
            if (!previous.isBefore(ceiling)) {
                return previous;
            }
            LocalDateTime next = previous.plusMinutes(5);
            committed = execute(refresh, shard, state, previous.minusMinutes(2), next.isAfter(ceiling) ? ceiling : next, false);
        } while (--remaining > 0 && committed.isBefore(ceiling));
        return committed;
    }

    private RuntimeCheckpoint load(String shard) {
        RuntimeCheckpoint state = checkpoints.load(shard);
        if (state == null) {
            throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "未初始化技能明细分片检查点", null);
        }
        if (state.isRunning()) {
            throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "分片刷新被占用", null);
        }
        return state;
    }

    private LocalDateTime execute(RuntimeRefreshMapper refresh, String shard, RuntimeCheckpoint state, LocalDateTime from, LocalDateTime until,
            boolean replay) {
        if (checkpoints.claim(shard, state.getVersion()) != 1) {
            throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "分片刷新被占用或检查点已变化", null);
        }
        long version = state.getVersion() + 1;
        RuntimeWindow window = RuntimeWindow.builder().fromTime(TIME.format(from)).untilTime(TIME.format(until)).shard(shard).replay(replay)
                .version(version).cursor("").build();
        recompute(refresh, window, state.getThroughTime());
        LocalDateTime committed = replay ? state.getThroughTime() : until;
        if (checkpoints.finish(shard, version, committed) != 1) {
            throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "技能明细分片写入权已变化，停止提交检查点", null);
        }
        return committed;
    }

    private void recompute(RuntimeRefreshMapper refresh, RuntimeWindow window, LocalDateTime previous) {
        String shard = window.getShard();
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
                    throw new BusinessException(ResponseEnum.BUSINESS_ERROR.getCode(), "批次锚点冲突或原始数据缺失，停止刷新", null);
                }
                RuntimeWindow anchored = scope.toBuilder().anchors(anchors).build();
                writePage(refresh, anchored);
                if (refresh.inconsistent(anchored) != 0) {
                    checkpoints.finish(shard, window.getVersion(), previous);
                    throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "技能明细对账失败", null);
                }
            }
            if (ids.size() < page.getPageSize()) {
                break;
            }
            page = page.toBuilder().cursor(ids.get(ids.size() - 1)).build();
        }
        refresh.executions(window);
        refresh.interfaceMetrics(window);
        refresh.batchMinutes(window);
        if (refresh.inconsistentMinutes(window) != 0) {
            checkpoints.finish(shard, window.getVersion(), previous);
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR.getCode(), "批量分钟对账失败", null);
        }
        refresh.interfaceCoverage(window);
        refresh.batchCoverage(window);
    }

    private void writePage(RuntimeRefreshMapper refresh, RuntimeWindow page) {
        refresh.tasks(page);
        refresh.modules(page);
        refresh.chains(page);
        refresh.batchCalls(page);
        refresh.expireCalls(page);
        refresh.expireTasks(page);
        refresh.expireModules(page);
        refresh.expireChains(page);
    }
}
