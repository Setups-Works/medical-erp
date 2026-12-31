package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.CardTerminal;
import com.setupsworks.marunthagam.modules.sales.dto.request.CardTerminalRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.CardTerminalBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CardTerminalListResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CardTerminalResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.CardTerminalMapper;
import com.setupsworks.marunthagam.modules.sales.repository.CardTerminalRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Card machines of a branch (ADM-02), with the same permissions as the payment modes beside them. Never deleted, only
 * switched off; the branch is fixed; the name is unique in the branch and the machine's ID in the business. A person sees
 * and changes only the branches they work in.
 */
@Service
public class CardTerminalService {

    private final CardTerminalRepository terminals;
    private final CardTerminalMapper mapper;
    private final PosBillService counter;
    private final AuditRecorder audit;
    private final Clock clock;

    CardTerminalService(CardTerminalRepository terminals, CardTerminalMapper mapper, PosBillService counter,
            AuditRecorder audit, Clock clock) {
        this.terminals = terminals;
        this.mapper = mapper;
        this.counter = counter;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CardTerminalListResponse list() {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        return new CardTerminalListResponse(terminals.findInOrder(tenantId).stream()
                .filter(t -> mine.containsKey(t.getBranchId())).map(t -> view(t, mine)).toList(),
                mine.entrySet().stream().map(e -> new CardTerminalBranchResponse(e.getKey(), e.getValue())).toList());
    }

    @Transactional
    public CardTerminalResponse create(CardTerminalRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        if (in.branchId() == null || !mine.containsKey(in.branchId())) {
            throw bad("branchId", "Choose a branch you work in.");
        }
        CardTerminal machine = new CardTerminal(tenantId, in.branchId(), details(in),
                TenantContext.userId().orElse(null), clock.instant());
        checkFree(tenantId, machine.getId(), in.branchId(), machine.details());
        save(machine);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CARD_TERMINAL, machine.getId(),
                "Added card machine " + machine.getName()).after(snapshot(machine)));
        return view(machine, mine);
    }

    @Transactional
    public CardTerminalResponse update(UUID id, CardTerminalRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        CardTerminal machine = terminals.findForUpdate(tenantId, id).filter(t -> mine.containsKey(t.getBranchId()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CARD_TERMINAL_NOT_FOUND",
                        "This card machine doesn't exist."));
        if (machine.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        CardTerminal.Details next = details(in);
        if (next.equals(machine.details())) {
            return view(machine, mine); // nothing changed: no new version, no audit entry
        }
        checkFree(tenantId, id, machine.getBranchId(), next);
        Map<String, Object> before = snapshot(machine);
        machine.change(next, TenantContext.userId().orElse(null), clock.instant());
        save(machine);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CARD_TERMINAL, id,
                "Changed card machine " + machine.getName()).before(before).after(snapshot(machine)));
        return view(machine, mine);
    }

    private void save(CardTerminal machine) {
        try {
            if (machine.isNew()) {
                terminals.save(machine);
            }
            terminals.flush();
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_card_terminal_")) {
                throw taken("name", "This card machine is already in the list.");
            }
            throw e;
        }
    }

    private Map<UUID, String> mine(UUID tenantId) {
        return counter.usableBranches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id,
                BranchSummary::name, (a, b) -> a, LinkedHashMap::new));
    }

    private void checkFree(UUID tenantId, UUID id, UUID branchId, CardTerminal.Details d) {
        terminals.findClashes(tenantId, id, branchId, d.name(), d.terminalCode()).stream().findFirst().ifPresent(o -> {
            boolean sameCode = d.terminalCode() != null && d.terminalCode().equals(o.getTerminalCode());
            throw sameCode ? taken("terminalCode", "Another card machine has this ID.")
                    : taken("name", "This branch already has a card machine with this name.");
        });
    }

    private static CardTerminal.Details details(CardTerminalRequest in) {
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
        return new CardTerminal.Details(name, provider, code, in.active());
    }

    private static String tidy(String text) {
        String t = text == null ? "" : text.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        return t.isEmpty() ? null : t;
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(ErrorKind.INVALID, "SALES_CARD_TERMINAL_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException taken(String field, String message) {
        return new MarunthagamException(ErrorKind.CONFLICT, "SALES_CARD_TERMINAL_TAKEN", message).setProperty("field", field);
    }

    private CardTerminalResponse view(CardTerminal t, Map<UUID, String> branches) {
        return mapper.toResponse(t, branches.get(t.getBranchId()));
    }

    private static Map<String, Object> snapshot(CardTerminal t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branchId", t.getBranchId().toString());
        m.put("name", t.getName());
        m.put("provider", t.getProvider());
        m.put("terminalCode", t.getTerminalCode());
        m.put("active", t.isActive());
        return m;
    }
}
