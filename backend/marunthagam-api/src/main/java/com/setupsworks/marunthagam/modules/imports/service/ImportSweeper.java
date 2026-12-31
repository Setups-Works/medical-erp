package com.setupsworks.marunthagam.modules.imports.service;

import java.time.Clock;
import java.util.List;

import com.setupsworks.marunthagam.modules.imports.repository.ImportJobStore;
import com.setupsworks.marunthagam.modules.imports.repository.ImportJobStore.Stale;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fails import jobs a worker left hanging (the server restarted while a file was being checked or created). A hanging
 * COMMITTING job created nothing: its transaction died with the server, so "run it again" is always safe. Looks
 * across tenants as the system (the one pre-tenant case TenantContext allows), then fails each job as its own tenant.
 */
@Component
class ImportSweeper {

    private static final Logger log = LoggerFactory.getLogger(ImportSweeper.class);
    static final String MESSAGE = "This import was interrupted before it finished (the server restarted). Nothing "
            + "from this attempt was imported. Please run it again.";

    private final ImportJobStore jobs;
    private final ImportWorker worker;
    private final ImportProperties properties;
    private final Clock clock;

    ImportSweeper(ImportJobStore jobs, ImportWorker worker, ImportProperties properties, Clock clock) {
        this.jobs = jobs;
        this.worker = worker;
        this.properties = properties;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onStartup() {
        sweep();
    }

    @Scheduled(fixedDelayString = "${meno.imports.sweep-interval:PT10M}", initialDelayString = "${meno.imports.sweep-interval:PT10M}")
    void sweep() {
        try {
            List<Stale> stale = TenantContext.callAsSystem(
                    () -> jobs.findStale(clock.instant().minus(properties.staleAfter())));
            for (Stale s : stale) {
                TenantContext.callAs(s.tenantId(), null, () -> {
                    worker.fail(s.id(), MESSAGE);
                    return null;
                });
                log.warn("import job {} was {} for too long and was marked FAILED", s.id(), s.status());
            }
        } catch (RuntimeException e) {
            log.error("import sweeper failed", e);
        }
    }
}
