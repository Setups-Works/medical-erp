package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.Masking;
import com.setupsworks.marunthagam.common.crypto.VaultTask;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.repository.TenantPolicyStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Field protection and key rotation (/admin/security, PLT-36): which sensitive fields are sealed (bank account numbers, patient data and prescriptions, customer and supplier PAN), under which key, how many rows are not
 * under the active key (or not sealed yet), when the keys were last rotated, and the move itself. Rotating re-wraps each row's data key under the active key (and seals PAN kept as plain text) so an old key can be
 * retired; the data and its ciphertext are not touched. A rotation is due once a year (configurable) or whenever rows are behind. Masking: people without security.data.unmask see PAN as XXXXXX234F. The vaults
 * are {@link VaultTask} beans of the modules that keep the fields. Needs security.policy.view to see and security.keys.manage to rotate.
 */
@Service
@EnableConfigurationProperties(KeyRotationService.Properties.class)
public class KeyRotationService {

    @ConfigurationProperties("meno.identity.key-rotation")
    public record Properties(@DefaultValue("365") int intervalDays, @DefaultValue("20") int historyLimit) {

        public Properties {
            if (intervalDays < 1 || historyLimit < 1) {
                throw new IllegalArgumentException("meno.identity.key-rotation: interval and history must be positive");
            }
        }
    }

    public static final String VIEW = TenantSecurityPolicyService.VIEW;
    public static final String MANAGE = "security.keys.manage";

    @Schema(name = "VaultStatus")
    public record VaultView(String vault, String label, boolean ready, String activeKeyId, long behind) {
    }

    @Schema(name = "KeyRotationRun")
    public record RotationView(String id, String vault, String activeKeyId, int rowsMoved, String status, String message, String by, Instant at) {
    }

    @Schema(name = "DataProtection")
    public record Status(List<VaultView> vaults, Instant lastRotation, boolean due, int intervalDays, boolean canUnmask, boolean canRotate, List<RotationView> history) {
    }

    @Schema(name = "KeyRotationResult")
    public record Result(int rowsMoved, int failed, List<RotationView> runs) {
    }

    private final List<VaultTask> vaults;
    private final TenantPolicyStore store;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    KeyRotationService(List<VaultTask> vaults, TenantPolicyStore store, Properties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock, PlatformTransactionManager transactionManager) {
        this.vaults = vaults.stream().sorted(java.util.Comparator.comparing(VaultTask::vault)).toList();
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Status status() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<VaultView> views = new ArrayList<>();
        boolean behind = false;
        for (VaultTask v : vaults) {
            long n = v.stale(tenantId);
            behind |= v.ready() && n > 0;
            views.add(new VaultView(v.vault(), v.label(), v.ready(), v.activeKeyId(), n));
        }
        Instant last = store.lastRotation(tenantId).orElse(null);
        boolean yearly = last != null && last.plus(Duration.ofDays(properties.intervalDays())).isBefore(clock.instant());
        return new Status(views, last, behind || yearly, properties.intervalDays(), permissions.has(Masking.PERMISSION), permissions.has(MANAGE), history(tenantId));
    }

    /** Moves every ready vault's rows under its active key. A vault with no key set is skipped; one failing does not stop the others. */
    public Result rotate() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        int total = 0;
        int failed = 0;
        for (VaultTask v : vaults) {
            if (!v.ready()) {
                continue;
            }
            Instant now = clock.instant();
            try {
                Long boxed = tx.execute(s -> v.rotate(tenantId));
                long moved = boxed == null ? 0 : boxed;
                total += (int) moved;
                tx.executeWithoutResult(s -> store.insertRotation(tenantId, UUID.randomUUID(), v.vault(), v.activeKeyId(), (int) moved, "DONE", null, by, now));
            } catch (RuntimeException e) {
                failed++;
                tx.executeWithoutResult(s -> store.insertRotation(tenantId, UUID.randomUUID(), v.vault(), v.activeKeyId(), 0, "FAILED", e.getMessage() == null ? "The move failed." : e.getMessage(), by, now));
            }
        }
        int moved = total;
        tx.executeWithoutResult(s -> audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.KEY_ROTATION, "keys", "Moved protected fields under the active keys (" + moved + " rows)")));
        return new Result(total, failed, history(tenantId).stream().limit(vaults.size()).toList());
    }

    private List<RotationView> history(UUID tenantId) {
        return store.rotations(tenantId, properties.historyLimit()).stream().map(r -> new RotationView(r.id().toString(), r.vault(), r.activeKeyId(), r.rowsMoved(), r.status(), r.message(), r.by(), r.at())).toList();
    }
}
