package com.cmbchina.infrastructure.report.supportimpl;

import com.cmbchina.domain.report.support.ReportQueryExecutor;
import com.google.common.collect.Lists;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.annotation.PreDestroy;
import org.springframework.stereotype.Component;

/** 报表 SQL 专用有界并发执行器。 */
@Component
public class ReportQueryExecutorImpl implements ReportQueryExecutor {
    private static final int THREAD_COUNT = 4;
    private static final int QUEUE_CAPACITY = 64;
    private final ExecutorService executor = new ThreadPoolExecutor(THREAD_COUNT, THREAD_COUNT, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<Runnable>(QUEUE_CAPACITY), new ThreadFactory() {
        private final AtomicInteger sequence = new AtomicInteger();

        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "report-query-" + sequence.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        }
    }, (task, pool) -> {
        if (pool.isShutdown()) {
            throw new RejectedExecutionException("报表查询线程池已关闭");
        }
        try {
            pool.getQueue().put(task);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new RejectedExecutionException("等待报表查询队列时线程被中断", exception);
        }
    });

    @Override
    public <T> Future<T> submit(Callable<T> query) {
        return executor.submit(query);
    }

    @Override
    public <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待报表查询时线程被中断", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException("报表查询执行失败", cause);
        }
    }

    @Override
    public <T> List<T> execute(List<Callable<T>> queries) {
        List<Future<T>> futures = Lists.newArrayList();
        try {
            for (Callable<T> query : queries) {
                futures.add(executor.submit(query));
            }
            List<T> results = Lists.newArrayListWithCapacity(futures.size());
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (InterruptedException exception) {
            cancel(futures);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待报表查询时线程被中断", exception);
        } catch (ExecutionException exception) {
            cancel(futures);
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException("报表查询执行失败", cause);
        } catch (RuntimeException exception) {
            cancel(futures);
            throw exception;
        }
    }

    private void cancel(List<? extends Future<?>> futures) {
        for (Future<?> future : futures) {
            if (!future.isDone()) {
                future.cancel(true);
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}
