package com.setupsworks.marunthagam.modules.imports.service;

import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs the slow parts of a job (checking every row, creating the valid ones) on a small bounded pool, after the
 * request's transaction has committed. The worker thread gets the job's tenant and user explicitly
 * ({@link TenantContext#callAs}), so RLS and the audit trail see the same tenant as the request that started it.
 * A job that hangs (restart mid-way) is failed later by {@link ImportSweeper}.
 */
@Component
class ImportDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ImportDispatcher.class);

    private final ThreadPoolExecutor pool;
    private final ImportWorker worker;

    ImportDispatcher(ImportProperties properties, ImportWorker worker) {
        this.worker = worker;
        AtomicInteger n = new AtomicInteger();
        ThreadFactory threads = r -> {
            Thread t = new Thread(r, "import-worker-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        this.pool = new ThreadPoolExecutor(properties.workers(), properties.workers(), 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(1, properties.queueCapacity())), threads,
                new ThreadPoolExecutor.AbortPolicy());
        this.pool.allowCoreThreadTimeOut(true);
    }

    /** True when the pool has room for another job (checked before an upload is accepted). */
    void requireCapacity() {
        if (pool.getQueue().remainingCapacity() == 0 && pool.getActiveCount() >= pool.getMaximumPoolSize()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "IMPORTS_BUSY",
                    "Other imports are still running. Please try again in a few minutes.");
        }
    }

    void validateAfterCommit(UUID tenantId, UUID userId, UUID jobId) {
        afterCommit(() -> submit(tenantId, userId, jobId, false));
    }

    void commitAfterCommit(UUID tenantId, UUID userId, UUID jobId) {
        afterCommit(() -> submit(tenantId, userId, jobId, true));
    }

    private void submit(UUID tenantId, UUID userId, UUID jobId, boolean commit) {
        try {
            pool.execute(() -> TenantContext.callAs(tenantId, userId, () -> {
                run(jobId, commit);
                return null;
            }));
        } catch (RejectedExecutionException e) {
            log.warn("import queue full, job {} will be failed by the sweeper", jobId);
        }
    }

    private void run(UUID jobId, boolean commit) {
        try {
            if (commit) {
                worker.commit(jobId);
            } else if (worker.claimValidation(jobId)) {
                worker.validate(jobId);
            }
        } catch (RuntimeException e) {
            // Never row values: the message of a database error can repeat them. The job id is enough to look up.
            log.error("import job {} failed ({})", jobId, e.getClass().getSimpleName(), e);
            try {
                worker.fail(jobId, "Something went wrong while processing this file. Nothing was imported by this "
                        + "attempt. Please run it again; if it keeps failing, contact support.");
            } catch (RuntimeException inner) {
                log.error("import job {} could not be marked failed", jobId, inner);
            }
        }
    }

    private static void afterCommit(Runnable work) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    work.run();
                }
            });
        } else {
            work.run();
        }
    }

    @PreDestroy
    void shutdown() {
        pool.shutdown();
    }
}
