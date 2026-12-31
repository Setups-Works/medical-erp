package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerGroup;
import com.setupsworks.marunthagam.modules.accounting.domain.SystemLedger;
import com.setupsworks.marunthagam.modules.accounting.domain.SystemLedgerGroup;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerGroupRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.SystemLedgerGroupRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.SystemLedgerRepository;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/** The groups and ledgers every business starts with (ACX-11, ACX-15). Call it inside a read-write transaction. */
@Component
class DefaultChart {

    private final LedgerGroupRepository groups;
    private final LedgerAccountRepository ledgers;
    private final SystemLedgerGroupRepository systemGroups;
    private final SystemLedgerRepository systemLedgers;
    private final VoucherBook vouchers;
    private final AuditRecorder audit;
    private final Clock clock;

    DefaultChart(LedgerGroupRepository groups, LedgerAccountRepository ledgers, SystemLedgerGroupRepository systemGroups,
            SystemLedgerRepository systemLedgers, VoucherBook vouchers, AuditRecorder audit, Clock clock) {
        this.groups = groups;
        this.ledgers = ledgers;
        this.systemGroups = systemGroups;
        this.systemLedgers = systemLedgers;
        this.vouchers = vouchers;
        this.audit = audit;
        this.clock = clock;
    }

    /** Creates whatever of the default chart the business does not have yet. */
    void ensure(UUID tenantId) {
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        ledgers.lockChart(tenantId);
        Map<String, UUID> groupIds = new HashMap<>();
        boolean changed = addGroups(tenantId, groupIds, by, now);
        changed |= addLedgers(tenantId, groupIds, by, now);
        if (changed) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, tenantId,
                    "Created the default chart of accounts"));
        }
    }

    private boolean addGroups(UUID tenantId, Map<String, UUID> ids, UUID by, Instant now) {
        groups.findByTenantIdAndSystemCodeIsNotNull(tenantId).forEach(g -> ids.put(g.getSystemCode(), g.getId()));
        boolean changed = false;
        for (SystemLedgerGroup g : systemGroups.findAllByOrderBySortOrder()) {
            if (!ids.containsKey(g.getCode())) {
                UUID parent = g.getParentCode() == null ? null : ids.get(g.getParentCode());
                ids.put(g.getCode(), groups.save(LedgerGroup.ofSystem(g, tenantId, parent, by, now)).getId());
                changed = true;
            }
        }
        groups.flush();
        return changed;
    }

    private boolean addLedgers(UUID tenantId, Map<String, UUID> groupIds, UUID by, Instant now) {
        Map<String, LedgerAccount> have = new HashMap<>();
        ledgers.findByTenantIdAndSystemCodeIsNotNull(tenantId).forEach(l -> have.put(l.getSystemCode(), l));
        boolean changed = false;
        for (SystemLedger s : systemLedgers.findByGroupCodeIsNotNullOrderBySortOrder()) {
            UUID group = groupIds.get(s.getGroupCode());
            LedgerAccount ledger = have.get(s.getCode());
            if (ledger != null && ledger.getGroupId() != null) {
                continue;
            }
            changed = true;
            if (ledger != null) {
                ledger.putUnder(group, by, now); // a posting made it before the chart was there
                continue;
            }
            List<LedgerAccount> twins = ledgers.findTwins(tenantId, s.getKind(), s.getName(), s.getCode(), Limit.of(1));
            if (twins.isEmpty()) {
                ledgers.save(LedgerAccount.ofSystem(s, tenantId, vouchers.freeCode(tenantId, s.getCode()), group, by,
                        now));
            } else {
                twins.getFirst().becomeSystem(s, group, by, now);
            }
        }
        ledgers.flush();
        return changed;
    }
}
