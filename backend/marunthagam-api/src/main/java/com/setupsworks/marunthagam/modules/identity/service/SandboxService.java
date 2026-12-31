package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.SignupFacade;
import com.setupsworks.marunthagam.modules.identity.repository.SandboxStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** The practice copy (PLT-38): its own business and sign-in, the masters and settings copied, no messages out. */
@Service
public class SandboxService {

    public static final String MANAGE = "tenancy.sandbox.manage";

    @Schema(name = "SandboxStatus")
    public record Status(boolean practiceCopy, boolean exists, String ownerEmail, java.time.Instant createdAt) {
    }

    public record Create(String email, String mobile, String password, String acceptedTermsVersion) {
    }

    private final SandboxStore store;
    private final SignupFacade signup;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    SandboxService(SandboxStore store, SignupFacade signup, PermissionChecker permissions, AuditRecorder audit,
            PlatformTransactionManager transactions, Clock clock) {
        this.store = store;
        this.signup = signup;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /** Everyone signed in may ask whether this is a practice copy: the screens say so. */
    public Status status() {
        UUID tenantId = TenantContext.requireTenantId();
        boolean practice = store.isSandbox(tenantId);
        var sandbox = permissions.has(MANAGE) ? store.ofSource(tenantId).orElse(null) : null;
        return new Status(practice, sandbox != null, sandbox == null ? null : sandbox.ownerEmail(),
                sandbox == null ? null : sandbox.createdAt());
    }

    public Status create(Create in) {
        permissions.require(MANAGE);
        UUID source = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        if (store.isSandbox(source)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IDENTITY_SANDBOX_NESTED",
                    "This is already a practice copy.");
        }
        if (store.ofSource(source).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IDENTITY_SANDBOX_EXISTS",
                    "Your practice copy already exists. Sign in to it with its own email.");
        }
        var options = signup.options();
        String state = store.stateCodeOf(source);
        String stateCode = state == null ? options.states().get(0).code() : state;
        String name = store.nameOf(source);
        String copyName = (name.length() > 90 ? name.substring(0, 90) : name) + " (practice)";
        String email = in.email().trim().toLowerCase(java.util.Locale.ROOT);
        // A new business is written outside this tenant's row-level scope; one transaction keeps it all or nothing.
        TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> {
            var outcome = signup.signUp(new SignupFacade.Command("Practice owner", in.mobile(), email, in.password(),
                    copyName, stateCode, null, options.startOptions().get(0), in.acceptedTermsVersion()), null);
            UUID target = outcome.account().tenantId();
            store.insert(target, source, email, by, clock.instant());
            store.copyMasters(source, target);
        }));
        tx.executeWithoutResult(s -> audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SETTINGS,
                source.toString(), "Created the practice copy")));
        return status();
    }
}
