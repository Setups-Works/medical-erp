package com.setupsworks.meno.modules.accounting.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.modules.accounting.repository.ChartStore;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.tenancy.api.CompanySetUp;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The chart of accounts (ACX-11, ACX-15): every business gets the default groups and ledgers when its company is set up
 * (or the first time the chart is opened, for businesses set up earlier). System records can be renamed, never deleted:
 * there is no delete here and the database refuses one.
 */
@Service
public class ChartService {

    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final ChartStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ChartService(ChartStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record GroupView(UUID id, String name, UUID parentId, String nature, boolean affectsGrossProfit,
            boolean system) {
    }

    public record ChartLedger(UUID id, String code, String name, String kind, UUID groupId, boolean system,
            boolean party) {
    }

    public record Chart(List<GroupView> groups, List<ChartLedger> ledgers) {
    }

    /** In the set-up's own transaction: the company and its chart are saved together or not at all. */
    @EventListener
    @Transactional
    public void on(CompanySetUp event) {
        createDefaults(event.tenantId());
    }

    @Transactional
    public Chart chart() {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        createDefaults(tenantId);
        return new Chart(
                store.groups(tenantId).stream().map(g -> new GroupView(g.id(), g.name(), g.parentId(), g.nature(),
                        g.affectsGrossProfit(), g.systemCode() != null)).toList(),
                store.ledgers(tenantId).stream().map(ChartService::view).toList());
    }

    @Transactional
    public ChartLedger renameLedger(UUID id, String text) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var ledger = store.ledger(tenantId, id).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
                "ACCOUNTING_LEDGER_NOT_FOUND", "That ledger does not exist."));
        if (ledger.party()) {
            throw new MenoException(HttpStatus.CONFLICT, "ACCOUNTING_LEDGER_IS_PARTY",
                    "Change this name on the supplier or customer itself.");
        }
        String name = rename("ledger_account", tenantId, id, ledger.name(), text);
        return new ChartLedger(id, ledger.code(), name, ledger.kind(), ledger.groupId(), ledger.systemCode() != null, false);
    }

    @Transactional
    public GroupView renameGroup(UUID id, String text) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var group = store.groups(tenantId).stream().filter(g -> g.id().equals(id)).findFirst()
                .orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND, "ACCOUNTING_GROUP_NOT_FOUND",
                        "That group does not exist."));
        String name = rename("ledger_group", tenantId, id, group.name(), text);
        return new GroupView(id, name, group.parentId(), group.nature(), group.affectsGrossProfit(),
                group.systemCode() != null);
    }

    private String rename(String table, UUID tenantId, UUID id, String before, String text) {
        String name = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 120 || CONTROL.matcher(name).find()) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "ACCOUNTING_LEDGER_NAME_INVALID",
                    "Enter a name of up to 120 characters.").setProperty("field", "name");
        }
        if (store.otherNamed(table, tenantId, id, name)) {
            throw new MenoException(HttpStatus.CONFLICT, "ACCOUNTING_LEDGER_NAME_TAKEN",
                    "There is already one with this name.").setProperty("field", "name");
        }
        if (!name.equals(before)) {
            store.rename(table, tenantId, id, name, TenantContext.userId().orElse(null), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, id, "Renamed " + before + " to " + name)
                    .before(Map.of("name", before)).after(Map.of("name", name)));
        }
        return name;
    }

    private void createDefaults(UUID tenantId) {
        if (store.createDefaults(tenantId, TenantContext.userId().orElse(null), clock.instant()) > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, tenantId,
                    "Created the default chart of accounts"));
        }
    }

    private static ChartLedger view(ChartStore.Ledger l) {
        return new ChartLedger(l.id(), l.code(), l.name(), l.kind(), l.groupId(), l.systemCode() != null, l.party());
    }
}
