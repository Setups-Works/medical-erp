package com.setupsworks.marunthagam.modules.trade.service;

import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import com.setupsworks.marunthagam.security.TenantContext;

/**
 * Runs work as the other business of a link, with no person and no web request: its records and audit trail must not
 * hold who asked or from which address. Call it outside a transaction (RLS takes the tenant when a connection is opened).
 */
final class OtherBusiness {

    private OtherBusiness() {
    }

    static <T> T call(UUID tenantId, Supplier<T> work) {
        return unnamed(() -> TenantContext.callAs(tenantId, null, work));
    }

    /** Only hides the web request; for a row written to the other business inside a shared transaction. */
    static <T> T unnamed(Supplier<T> work) {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        RequestContextHolder.resetRequestAttributes();
        try {
            return work.get();
        } finally {
            if (request != null) {
                RequestContextHolder.setRequestAttributes(request);
            }
        }
    }
}
