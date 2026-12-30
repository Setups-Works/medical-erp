package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.modules.accounting.repository.ChartStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartyDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanySetUp;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The chart of accounts (ACX-11, ACX-15): every business gets the default groups and ledgers when its company is set up
 * (or the first time the chart is opened, for businesses set up earlier). System records can be renamed, never deleted:
 * only a group of the business's own can be moved or, when empty, deleted; the database refuses it for a system one.
 */
@Service
public class ChartService {

    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final ChartStore store;
    private final PartyDirectory parties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ChartService(ChartStore store, PartyDirectory parties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.parties = parties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final String OPENING = "accounting.opening.manage";

    public record GroupView(UUID id, String name, UUID parentId, String nature, boolean affectsGrossProfit,
            boolean system, int partyLedgers) {
    }

    public record ChartLedger(UUID id, String code, String name, String kind, UUID groupId, boolean system,
            boolean party, String openingAmount, String openingSide) {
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
        if (store.syncParties(tenantId, parties.all(tenantId), user(), clock.instant()) > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, tenantId,
                    "Brought the party ledgers up to date"));
        }
        var counts = store.partyCounts(tenantId);
        return new Chart(
                store.groups(tenantId).stream().map(g -> view(g, g.name(), counts.getOrDefault(g.id(), 0))).toList(),
                store.ledgers(tenantId).stream().map(ChartService::view).toList());
    }

    @Transactional
    public ChartLedger renameLedger(UUID id, String text) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var ledger = ledger(tenantId, id);
        if (ledger.party()) {
            throw partyLedger("Change this name on the supplier or customer itself.");
        }
        String name = rename("ledger_account", tenantId, id, ledger.name(), text);
        return view(new ChartStore.Ledger(id, ledger.code(), name, ledger.kind(), ledger.groupId(), ledger.systemCode(),
                false, ledger.opening(), ledger.openingSide()));
    }

    @Transactional
    public GroupView renameGroup(UUID id, String text) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var group = group(tenantId, id);
        String name = rename("ledger_group", tenantId, id, group.name(), text);
        return view(group, name, store.partyCounts(tenantId).getOrDefault(id, 0));
    }

    /** ACX-03: a sub-group of one's own; it takes the nature of the group it sits under. */
    @Transactional
    public GroupView addGroup(UUID parentId, String text) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var parent = group(tenantId, parentId);
        String name = clean(text);
        if (store.groupNamed(tenantId, name)) {
            throw taken();
        }
        UUID id = Uuids.v7();
        store.insertGroup(tenantId, id, name, parent.id(), user(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, id, "Added ledger group " + name)
                .after(Map.of("name", name, "parent", parent.name())));
        return new GroupView(id, name, parent.id(), parent.nature(), parent.affectsGrossProfit(), false, 0);
    }

    /**
     * ACX-14: puts a group of one's own under another one. The new parent must be of the same nature and on the same side of
     * gross profit, so no ledger changes from, say, an asset to a cost and the profit of earlier periods stays as it was.
     */
    @Transactional
    public GroupView moveGroup(UUID id, UUID parentId) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        store.lockGroups(tenantId);
        var group = own(tenantId, id);
        var parent = group(tenantId, parentId);
        var parents = new java.util.HashMap<UUID, UUID>();
        store.groups(tenantId).forEach(g -> parents.put(g.id(), g.parentId()));
        for (UUID up = parentId; up != null; up = parents.get(up)) {
            if (up.equals(id)) {
                throw invalid("ACCOUNTING_GROUP_LOOP", "A group cannot sit under itself or its own sub-group.", "parentId");
            }
        }
        if (!parent.nature().equals(group.nature()) || parent.affectsGrossProfit() != group.affectsGrossProfit()) {
            throw invalid("ACCOUNTING_GROUP_NATURE_DIFFERS",
                    "Choose a group of the same kind, so earlier reports stay the same.", "parentId");
        }
        if (!parentId.equals(group.parentId())) {
            store.moveGroup(tenantId, id, parentId, user(), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, id, "Moved ledger group " + group.name())
                    .before(Map.of("parent", group.parentId() == null ? "" : group(tenantId, group.parentId()).name()))
                    .after(Map.of("parent", parent.name())));
        }
        return view(group(tenantId, id), group.name(), store.partyCounts(tenantId).getOrDefault(id, 0));
    }

    /** ACX-14: only a group of one's own that holds no ledger and no sub-group. */
    @Transactional
    public void deleteGroup(UUID id) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        store.lockGroups(tenantId);
        var group = own(tenantId, id);
        if (store.groups(tenantId).stream().anyMatch(g -> id.equals(g.parentId())) || store.groupHasLedgers(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_GROUP_NOT_EMPTY",
                    "This group still has ledgers or sub-groups, so it can't be deleted.");
        }
        store.deleteGroup(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.LEDGER, id, "Deleted ledger group " + group.name())
                .before(Map.of("name", group.name())));
    }

    private ChartStore.Group own(UUID tenantId, UUID id) {
        var group = group(tenantId, id);
        if (group.systemCode() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_GROUP_IS_SYSTEM",
                    "This group belongs to the chart of accounts. It can only be renamed.");
        }
        return group;
    }

    /** ACX-03: the opening balance of a ledger; zero clears it. A party's opening is kept on the party. */
    @Transactional
    public ChartLedger setOpening(UUID id, String amountText, String side) {
        permissions.require(OPENING);
        UUID tenantId = TenantContext.requireTenantId();
        var ledger = ledger(tenantId, id);
        if (ledger.party()) {
            throw partyLedger("Enter this opening balance on the supplier or customer itself.");
        }
        if (amountText == null || !MONEY.matcher(amountText.trim()).matches()) {
            throw invalid("ACCOUNTING_LEDGER_AMOUNT_INVALID", "Enter an amount in rupees with up to 2 decimals.", "amount");
        }
        BigDecimal amount = new BigDecimal(amountText.trim());
        boolean none = amount.signum() == 0;
        if (!none && !"DR".equals(side) && !"CR".equals(side)) {
            throw invalid("ACCOUNTING_LEDGER_SIDE_REQUIRED", "Choose Dr or Cr.", "side");
        }
        String to = none ? null : side;
        store.setOpening(tenantId, id, amount, to, user(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER_ACCOUNT, id,
                "Set the opening balance of ledger " + ledger.name())
                .before(Map.of("amount", money(ledger.opening()), "side", String.valueOf(ledger.openingSide())))
                .after(Map.of("amount", money(amount), "side", String.valueOf(to))));
        return view(new ChartStore.Ledger(id, ledger.code(), ledger.name(), ledger.kind(), ledger.groupId(),
                ledger.systemCode(), false, amount, to));
    }

    private String rename(String table, UUID tenantId, UUID id, String before, String text) {
        String name = clean(text);
        if (store.otherNamed(table, tenantId, id, name)) {
            throw taken();
        }
        if (!name.equals(before)) {
            store.rename(table, tenantId, id, name, user(), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, id, "Renamed " + before + " to " + name)
                    .before(Map.of("name", before)).after(Map.of("name", name)));
        }
        return name;
    }

    private void createDefaults(UUID tenantId) {
        if (store.createDefaults(tenantId, user(), clock.instant()) > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, tenantId,
                    "Created the default chart of accounts"));
        }
    }

    private static UUID user() {
        return TenantContext.userId().orElse(null);
    }

    private ChartStore.Group group(UUID tenantId, UUID id) {
        return store.groups(tenantId).stream().filter(g -> g.id().equals(id)).findFirst().orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_GROUP_NOT_FOUND", "That group does not exist."));
    }

    private ChartStore.Ledger ledger(UUID tenantId, UUID id) {
        return store.ledger(tenantId, id).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_LEDGER_NOT_FOUND", "That ledger does not exist."));
    }

    private static String clean(String text) {
        String name = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 120 || CONTROL.matcher(name).find()) {
            throw invalid("ACCOUNTING_LEDGER_NAME_INVALID", "Enter a name of up to 120 characters.", "name");
        }
        return name;
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static MarunthagamException taken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_LEDGER_NAME_TAKEN", "There is already one with this name.")
                .setProperty("field", "name");
    }

    private static MarunthagamException partyLedger(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_LEDGER_IS_PARTY", message);
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static GroupView view(ChartStore.Group g, String name, int partyLedgers) {
        return new GroupView(g.id(), name, g.parentId(), g.nature(), g.affectsGrossProfit(), g.systemCode() != null,
                partyLedgers);
    }

    private static ChartLedger view(ChartStore.Ledger l) {
        return new ChartLedger(l.id(), l.code(), l.name(), l.kind(), l.groupId(), l.systemCode() != null, l.party(),
                money(l.opening()), l.openingSide());
    }
}
