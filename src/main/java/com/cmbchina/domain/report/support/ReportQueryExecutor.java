package com.cmbchina.domain.report.support;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

/** 并行执行相互独立的报表查询。 */
public interface ReportQueryExecutor {
    /** 提交独立叶子查询，禁止在工作线程内等待同一线程池的子查询。 */
    <T> Future<T> submit(Callable<T> query);

    /** 在请求线程读取查询结果，异常原样向上传递。 */
    <T> T await(Future<T> future);

    /** 并行执行查询并按输入顺序返回结果。 */
    <T> List<T> execute(List<Callable<T>> queries);
}
