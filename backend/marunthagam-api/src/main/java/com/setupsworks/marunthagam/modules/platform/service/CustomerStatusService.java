package com.setupsworks.marunthagam.modules.platform.service;

import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore.CustomerRow;
import com.setupsworks.marunthagam.modules.platform.service.CustomerAdminService.Business;
import com.setupsworks.marunthagam.security.PlatformAccess;
import com.setupsworks.marunthagam.security.TenantStatusGate;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suspend and resume a business (PLT-15). A suspended business is refused at sign-in, at token refresh and on every
 * API call ({@code TenantStatusFilter}); nothing is deleted, and resuming brings everything back. Every action needs
 * a reason and is recorded in {@code platform_change} (the staff audit); the reason stays on the business while it is
 * suspended. The row is changed only by the security-definer function {@code platform_set_tenant_status}.
 */
@Service
public class CustomerStatusService {

    static final String MANAGE = "platform.customer.manage";
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final BusinessStore store;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final TenantStatusGate gate;
    private final PrivilegedGate privileged;

    CustomerStatusService(BusinessStore store, PlatformAccess access, PlatformChangeLog changes, TenantStatusGate gate,
            PrivilegedGate privileged) {
        this.privileged = privileged;
        this.store = store;
        this.access = access;
        this.changes = changes;
        this.gate = gate;
    }

    @Transactional
    public Business suspend(UUID id, String reason) {
        return change(id, reason, "SUSPENDED", "TENANT_SUSPEND", "Suspended", "PLATFORM_CUSTOMER_ALREADY_SUSPENDED",
                "This business is already suspended.");
    }

    @Transactional
    public Business resume(UUID id, String reason) {
        return change(id, reason, "ACTIVE", "TENANT_RESUME", "Resumed", "PLATFORM_CUSTOMER_NOT_SUSPENDED",
                "This business isn't suspended.");
    }

    private Business change(UUID id, String rawReason, String status, String action, String verb, String conflictCode,
            String conflictMessage) {
        access.require(MANAGE);
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.length() < 3 || reason.length() > 300 || CONTROL.matcher(reason).find()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_CUSTOMER_REASON_INVALID",
                    "Give a reason of 3 to 300 characters.");
        }
        CustomerRow before = store.find(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist."));
        // SEC-06: elevation and the two-person rule, when switched on. Inside this transaction, so a refusal changes nothing.
        privileged.require(action, id, before.name());
        if (!store.setStatus(id, status, reason, access.requireUserId())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, conflictCode, conflictMessage);
        }
        gate.forget(id);
        changes.record(action, id.toString(), verb + " " + before.name() + ": " + reason);
        CustomerRow after = store.find(id).orElseThrow();
        return CustomerAdminService.view(after, store.requiredSteps());
    }
}
