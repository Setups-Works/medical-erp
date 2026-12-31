package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.TenantHealthProbe;
import com.setupsworks.marunthagam.modules.sales.repository.SalesHealthStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesHealthStore.Waiting;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The two GST queues on the tenant health page (PLT-40): wholesale invoices still waiting for their e-invoice (IRN) and
 * e-way bills prepared but not generated. Both are about the age of the oldest one: amber after the queue warn limit,
 * red after the critical limit. Marunthagam prepares and exports these documents and never files on the portal (AGENTS.md
 * rule 15), so the fix is always the page where the person makes or exports them.
 */
class QueueHealthProbes {

    /** The permission of the e-invoice list (the same one {@code EInvoiceManagementService} asks for). */
    static final String INVOICE_VIEW = "sales.invoice.view";

    private QueueHealthProbes() {
    }

    @Component
    @Order(30)
    static class EInvoiceQueue implements TenantHealthProbe {

        static final String CODE = "EINVOICE_QUEUE";
        static final String TITLE = "E-invoice queue";

        private final SalesHealthStore store;
        private final SettingsFacade settings;

        EInvoiceQueue(SalesHealthStore store, SettingsFacade settings) {
            this.store = store;
            this.settings = settings;
        }

        @Override
        public String code() {
            return CODE;
        }

        @Override
        public String title() {
            return TITLE;
        }

        @Override
        @Transactional(readOnly = true)
        public HealthCheck check(UUID tenantId, Instant now, Thresholds t) {
            if (!settings.flag("einvoice.enabled")) {
                return HealthCheck.notApplicable(CODE, TITLE, "E-invoicing is switched off for this business.");
            }
            long waiting = store.countPendingEInvoices(tenantId);
            if (waiting == 0) {
                return HealthCheck.ok(CODE, TITLE, "No invoice is waiting for its e-invoice.");
            }
            List<Waiting> rows = store.pendingEInvoices(tenantId, t.maxItems());
            return queue(CODE, TITLE, waiting, rows, now, t,
                    waiting + (waiting == 1 ? " invoice is" : " invoices are") + " waiting for an e-invoice. The oldest was posted ",
                    "Make the e-invoices, or check the e-invoice settings if they keep being refused.", "Open E-invoices",
                    "/gst/e-invoices", INVOICE_VIEW);
        }
    }

    @Component
    @Order(40)
    static class EwayQueue implements TenantHealthProbe {

        static final String CODE = "EWAY_QUEUE";
        static final String TITLE = "E-way bill queue";

        private final SalesHealthStore store;

        EwayQueue(SalesHealthStore store) {
            this.store = store;
        }

        @Override
        public String code() {
            return CODE;
        }

        @Override
        public String title() {
            return TITLE;
        }

        @Override
        @Transactional(readOnly = true)
        public HealthCheck check(UUID tenantId, Instant now, Thresholds t) {
            long waiting = store.countPreparedEwayBills(tenantId);
            if (waiting == 0) {
                return HealthCheck.ok(CODE, TITLE, "No e-way bill is waiting to be generated.");
            }
            List<Waiting> rows = store.preparedEwayBills(tenantId, t.maxItems());
            return queue(CODE, TITLE, waiting, rows, now, t,
                    waiting + (waiting == 1 ? " e-way bill is" : " e-way bills are") + " prepared and not generated yet. The oldest was prepared ",
                    "Export the prepared bills, generate them on the e-way bill portal and enter the numbers.",
                    "Open E-way bills", "/gst/eway-bills", EwayBillService.VIEW);
        }
    }

    private static TenantHealthProbe.HealthCheck queue(String code, String title, long waiting, List<Waiting> rows, Instant now,
            TenantHealthProbe.Thresholds t, String detailStart, String hint, String fixLabel, String fixPath,
            String fixPermission) {
        Instant oldest = rows.get(0).since();
        TenantHealthProbe.Status status = TenantHealthProbe.Thresholds.byAge(Duration.between(oldest, now),
                t.queueWarnHours(), t.queueCriticalHours());
        List<TenantHealthProbe.Item> items = rows.stream()
                .map(w -> new TenantHealthProbe.Item(w.label(), w.since(), null)).toList();
        return new TenantHealthProbe.HealthCheck(code, title, status, waiting, oldest,
                detailStart + age(oldest, now) + ".", hint, items, fixLabel, fixPath, fixPermission);
    }

    /** "5 hours ago" / "3 days ago". */
    static String age(Instant then, Instant now) {
        long hours = Math.max(0, Duration.between(then, now).toHours());
        if (hours < 1) {
            return "less than an hour ago";
        }
        return hours < 48 ? hours + (hours == 1 ? " hour ago" : " hours ago") : hours / 24 + " days ago";
    }
}
