package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.repository.CardTerminalStore;
import com.setupsworks.marunthagam.modules.sales.repository.CardTerminalStore.Row;
import com.setupsworks.marunthagam.modules.sales.repository.CardTerminalStore.Values;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Card machines of a branch (ADM-02), with the same permissions as the payment modes beside them. Never deleted, only
 * switched off; the branch is fixed; the name is unique in the branch and the machine's ID in the business. A person sees
 * and changes only the branches they work in.
 */
@Service
public class CardTerminalService {

    private final CardTerminalStore store;
    private final PosBillService counter;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CardTerminalService(CardTerminalStore store, PosBillService counter, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.counter = counter;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record CardTerminal(UUID id, UUID branchId, String branchName, String name, String provider, String terminalCode,
            boolean active, long version) {
    }

    public record CardTerminalBranch(UUID id, String name) {
    }

    /** {@code branches}: where this person may add a machine. */
    public record CardTerminalList(List<CardTerminal> items, List<CardTerminalBranch> branches) {
    }

    public record CardTerminalInput(UUID branchId, String name, String provider, String terminalCode, boolean active) {
    }

    @Transactional(readOnly = true)
    public CardTerminalList list() {
        permissions.require(DocumentMasterService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        return new CardTerminalList(store.all(tenantId, false).stream().filter(r -> mine.containsKey(r.values().branchId())).map(r -> view(r, mine)).toList(),
                mine.entrySet().stream().map(e -> new CardTerminalBranch(e.getKey(), e.getValue())).toList());
    }

    @Transactional
    public CardTerminal create(CardTerminalInput in) {
        permissions.require(DocumentMasterService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        if (in.branchId() == null || !mine.containsKey(in.branchId())) {
            throw bad("branchId", "Choose a branch you work in.");
        }
        Values v = values(in, in.branchId());
        checkFree(tenantId, null, v);
        UUID id = Uuids.v7();
        try {
            store.insert(tenantId, id, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw taken("name", "This card machine is already in the list.");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CARD_TERMINAL, id, "Added card machine " + v.name()).after(snapshot(v)));
        return view(new Row(id, v, 0), mine);
    }

    @Transactional
    public CardTerminal update(UUID id, CardTerminalInput in, long version) {
        permissions.require(DocumentMasterService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        Row now = store.find(tenantId, id, true).filter(r -> mine.containsKey(r.values().branchId()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CARD_TERMINAL_NOT_FOUND", "This card machine doesn't exist."));
        if (now.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values v = values(in, now.values().branchId());
        if (v.equals(now.values())) {
            return view(now, mine); // nothing changed: no new version, no audit entry
        }
        checkFree(tenantId, id, v);
        try {
            store.update(tenantId, id, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw taken("name", "This card machine is already in the list.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CARD_TERMINAL, id, "Changed card machine " + v.name()).before(snapshot(now.values())).after(snapshot(v)));
        return view(new Row(id, v, version + 1), mine);
    }

    private Map<UUID, String> mine(UUID tenantId) {
        return counter.usableBranches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id, BranchSummary::name, (a, b) -> a, LinkedHashMap::new));
    }

    private void checkFree(UUID tenantId, UUID id, Values v) {
        store.clash(tenantId, id, v).ifPresent(other -> {
            boolean sameCode = v.terminalCode() != null && v.terminalCode().equals(other.values().terminalCode());
            throw sameCode ? taken("terminalCode", "Another card machine has this ID.") : taken("name", "This branch already has a card machine with this name.");
        });
    }

    private static Values values(CardTerminalInput in, UUID branchId) {
        String name = tidy(in.name());
        if (name == null || name.length() > 40) {
            throw bad("name", "Enter a name of up to 40 characters.");
        }
        String provider = tidy(in.provider());
        if (provider != null && provider.length() > 60) {
            throw bad("provider", "Keep it to 60 characters.");
        }
        String code = tidy(in.terminalCode());
        code = code == null ? null : code.toUpperCase(Locale.ROOT);
        if (code != null && !code.matches("[A-Z0-9]{4,12}")) {
            throw bad("terminalCode", "Enter the machine's ID (TID): 4 to 12 letters and digits. Never a card number.");
        }
        return new Values(branchId, name, provider, code, in.active());
    }

    private static String tidy(String text) {
        String t = text == null ? "" : text.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        return t.isEmpty() ? null : t;
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CARD_TERMINAL_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException taken(String field, String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "SALES_CARD_TERMINAL_TAKEN", message).setProperty("field", field);
    }

    private static CardTerminal view(Row r, Map<UUID, String> branches) {
        Values v = r.values();
        return new CardTerminal(r.id(), v.branchId(), branches.get(v.branchId()), v.name(), v.provider(), v.terminalCode(), v.active(), r.version());
    }

    private static Map<String, Object> snapshot(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branchId", v.branchId().toString());
        m.put("name", v.name());
        m.put("provider", v.provider());
        m.put("terminalCode", v.terminalCode());
        m.put("active", v.active());
        return m;
    }
}
