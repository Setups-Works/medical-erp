package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerGroup;
import com.setupsworks.marunthagam.modules.accounting.dto.request.LedgerOpeningRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.NewLedgerGroupRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ChartLedgerResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ChartResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerGroupResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.ChartMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.GroupCount;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.PartyLedger;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerGroupRepository;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartyDirectory;
import com.setupsworks.marunthagam.modules.party.api.PartyDirectory.PartyName;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanySetUp;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The chart of accounts (ACX-11, ACX-15): every business gets the default groups and ledgers when its company is set up
 * (or the first time the chart is opened, for businesses set up earlier). System records can be renamed, never deleted:
 * only a group of the business's own can be moved or, when empty, deleted; the database refuses it for a system one.
 */
@Service
public class ChartService {

    private static final int NAME_MAX = 120;
    private static final int CODE_MAX = 20;
    private static final Limit LISTED = Limit.of(1000);
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final String CREDITORS = "SUNDRY_CREDITORS";
    private static final String DEBTORS = "SUNDRY_DEBTORS";

    private final LedgerGroupRepository groups;
    private final LedgerAccountRepository ledgers;
    private final DefaultChart defaults;
    private final ChartMapper mapper;
    private final PartyDirectory parties;
    private final AuditRecorder audit;
    private final Clock clock;

    ChartService(LedgerGroupRepository groups, LedgerAccountRepository ledgers, DefaultChart defaults, ChartMapper mapper,
            PartyDirectory parties, AuditRecorder audit, Clock clock) {
        this.groups = groups;
        this.ledgers = ledgers;
        this.defaults = defaults;
        this.mapper = mapper;
        this.parties = parties;
        this.audit = audit;
        this.clock = clock;
    }

    /** In the set-up's own transaction: the company and its chart are saved together or not at all. */
    @EventListener
    @Transactional
    public void on(CompanySetUp event) {
        defaults.ensure(event.tenantId());
    }

    /** Not read-only: it first adds what the chart is missing. */
    @Transactional
    public ChartResponse chart() {
        UUID tenantId = TenantContext.requireTenantId();
        defaults.ensure(tenantId);
        if (syncParties(tenantId, parties.all(tenantId))) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, tenantId,
                    "Brought the party ledgers up to date"));
        }
        Map<UUID, Long> counts = ledgers.countPartyLedgers(tenantId).stream()
                .collect(Collectors.toMap(GroupCount::getGroupId, GroupCount::getLedgers));
        return new ChartResponse(
                groups.findByTenantIdOrderBySortOrderAscNameAsc(tenantId).stream()
                        .map(g -> mapper.toResponse(g, counts.getOrDefault(g.getId(), 0L).intValue())).toList(),
                ledgers.findByTenantIdAndPartyIdIsNullOrderByNameAscCodeAsc(tenantId, LISTED).stream()
                        .map(mapper::toResponse).toList());
    }

    @Transactional
    public ChartLedgerResponse renameLedger(UUID id, String text) {
        UUID tenantId = TenantContext.requireTenantId();
        LedgerAccount ledger = ledger(tenantId, id);
        if (ledger.isParty()) {
            throw partyLedger("Change this name on the supplier or customer itself.");
        }
        String name = clean(text);
        if (ledgers.nameTaken(tenantId, name, id)) {
            throw nameTaken();
        }
        String before = ledger.getName();
        if (!name.equals(before)) {
            ledger.rename(name, user(), clock.instant());
            renamed(id, before, name);
        }
        return mapper.toResponse(ledger);
    }

    @Transactional
    public LedgerGroupResponse renameGroup(UUID id, String text) {
        UUID tenantId = TenantContext.requireTenantId();
        LedgerGroup group = groups.findForUpdate(tenantId, id).orElseThrow(ChartService::groupNotFound);
        String name = clean(text);
        if (groups.existsByTenantIdAndNameIgnoreCaseAndIdNot(tenantId, name, id)) {
            throw nameTaken();
        }
        String before = group.getName();
        if (!name.equals(before)) {
            group.rename(name, user(), clock.instant());
            renamed(id, before, name);
        }
        return response(group);
    }

    /** ACX-03: a sub-group of one's own; it takes the nature of the group it sits under. */
    @Transactional
    public LedgerGroupResponse addGroup(NewLedgerGroupRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        ledgers.lockChart(tenantId);
        LedgerGroup parent = groups.findByTenantIdAndId(tenantId, r.parentId())
                .orElseThrow(ChartService::groupNotFound);
        String name = clean(r.name());
        if (groups.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw nameTaken();
        }
        LedgerGroup group = groups.saveAndFlush(LedgerGroup.under(parent, name, user(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, group.getId(), "Added ledger group " + name)
                .after(Map.of("name", name, "parent", parent.getName())));
        return mapper.toResponse(group, 0);
    }

    /**
     * ACX-14: puts a group of one's own under another one. The new parent must be of the same nature and on the same side of
     * gross profit, so no ledger changes from, say, an asset to a cost and the profit of earlier periods stays as it was.
     */
    @Transactional
    public LedgerGroupResponse moveGroup(UUID id, UUID parentId) {
        Map<UUID, LedgerGroup> all = lockGroups(TenantContext.requireTenantId());
        LedgerGroup group = own(all, id);
        LedgerGroup parent = group(all, parentId);
        for (LedgerGroup up = parent; up != null; up = up.getParentId() == null ? null : all.get(up.getParentId())) {
            if (up == group) {
                throw AccountingErrors.invalid("ACCOUNTING_GROUP_LOOP",
                        "A group cannot sit under itself or its own sub-group.", "parentId");
            }
        }
        if (!parent.reportsLike(group)) {
            throw AccountingErrors.invalid("ACCOUNTING_GROUP_NATURE_DIFFERS",
                    "Choose a group of the same kind, so earlier reports stay the same.", "parentId");
        }
        if (!parentId.equals(group.getParentId())) {
            String before = group.getParentId() == null ? "" : all.get(group.getParentId()).getName();
            group.moveUnder(parent, user(), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, id,
                    "Moved ledger group " + group.getName())
                    .before(Map.of("parent", before)).after(Map.of("parent", parent.getName())));
        }
        return response(group);
    }

    /** ACX-14: only a group of one's own that holds no ledger and no sub-group. */
    @Transactional
    public void deleteGroup(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, LedgerGroup> all = lockGroups(tenantId);
        LedgerGroup group = own(all, id);
        if (all.values().stream().anyMatch(g -> id.equals(g.getParentId()))
                || ledgers.existsByTenantIdAndGroupId(tenantId, id)) {
            throw AccountingErrors.conflict("ACCOUNTING_GROUP_NOT_EMPTY",
                    "This group still has ledgers or sub-groups, so it can't be deleted.");
        }
        groups.delete(group);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.LEDGER, id, "Deleted ledger group " + group.getName())
                .before(Map.of("name", group.getName())));
    }

    /** ACX-03: the opening balance of a ledger; zero clears it. A party's opening is kept on the party. */
    @Transactional
    public ChartLedgerResponse setOpening(UUID id, LedgerOpeningRequest r) {
        LedgerAccount ledger = ledger(TenantContext.requireTenantId(), id);
        if (ledger.isParty()) {
            throw partyLedger("Enter this opening balance on the supplier or customer itself.");
        }
        if (r.amount() == null || !MONEY.matcher(r.amount().trim()).matches()) {
            throw AccountingErrors.invalid("ACCOUNTING_LEDGER_AMOUNT_INVALID",
                    "Enter an amount in rupees with up to 2 decimals.", "amount");
        }
        BigDecimal amount = new BigDecimal(r.amount().trim());
        if (amount.signum() != 0 && !"DR".equals(r.side()) && !"CR".equals(r.side())) {
            throw AccountingErrors.invalid("ACCOUNTING_LEDGER_SIDE_REQUIRED", "Choose Dr or Cr.", "side");
        }
        Map<String, Object> before = opening(ledger);
        ledger.setOpening(amount, r.side(), user(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER_ACCOUNT, id,
                "Set the opening balance of ledger " + ledger.getName()).before(before).after(opening(ledger)));
        return mapper.toResponse(ledger);
    }

    /**
     * ACX-16: a ledger for every party that has none, under Sundry Creditors or Sundry Debtors, named as the party is.
     * Returns whether any ledger was added or changed.
     */
    private boolean syncParties(UUID tenantId, List<PartyName> all) {
        Map<UUID, PartyLedger> have = ledgers.findPartyLedgers(tenantId).stream()
                .collect(Collectors.toMap(PartyLedger::getPartyId, Function.identity()));
        Map<String, LedgerGroup> system = groups.findByTenantIdAndSystemCodeIsNotNull(tenantId).stream()
                .collect(Collectors.toMap(LedgerGroup::getSystemCode, Function.identity()));
        Set<String> codes = null;
        Instant now = clock.instant();
        boolean changed = false;
        for (PartyName party : all) {
            LedgerGroup group = system.get(party.supplier() ? CREDITORS : DEBTORS);
            String name = SearchText.tidy(party.name());
            name = name.length() > NAME_MAX ? name.substring(0, NAME_MAX).trim() : name;
            PartyLedger ledger = have.get(party.id());
            if (ledger == null) {
                codes = codes == null ? new HashSet<>(ledgers.findCodes(tenantId)) : codes;
                String code = partyCode(party, codes);
                codes.add(code.toLowerCase(Locale.ROOT));
                ledgers.save(LedgerAccount.ofParty(tenantId, party.id(), code, name,
                        party.supplier() ? "LIABILITY" : "ASSET", group.getId(), user(), now));
                changed = true;
            } else if (!ledger.getName().equals(name) || ledger.getGroupId() == null) {
                changed |= follow(tenantId, party.id(), name, group, now);
            }
        }
        ledgers.flush();
        return changed;
    }

    /** Gives a party's ledger the party's name, and its group when a posting made the ledger without one. */
    private boolean follow(UUID tenantId, UUID partyId, String name, LedgerGroup group, Instant now) {
        LedgerAccount ledger = ledgers.findByTenantIdAndPartyId(tenantId, partyId).orElseThrow();
        boolean placed = ledger.getGroupId() == null && group.getNature().equals(ledger.getKind());
        if (placed) {
            ledger.putUnder(group.getId(), user(), now);
        }
        boolean renamed = !ledger.getName().equals(name);
        if (renamed) {
            ledger.rename(name, user(), now);
        }
        return placed || renamed;
    }

    /** The party's own code behind SUP- or CUS-; the end of its id when it has none, or when that is too long or taken. */
    private static String partyCode(PartyName party, Set<String> taken) {
        String prefix = party.supplier() ? "SUP-" : "CUS-";
        String own = party.code() == null ? "" : party.code().replaceAll("[^A-Za-z0-9._/-]", "");
        String code = prefix + own;
        if (own.isEmpty() || code.length() > CODE_MAX || taken.contains(code.toLowerCase(Locale.ROOT))) {
            return prefix + party.id().toString().replace("-", "").substring(20);
        }
        return code;
    }

    private Map<UUID, LedgerGroup> lockGroups(UUID tenantId) {
        Map<UUID, LedgerGroup> all = new HashMap<>();
        groups.lockAll(tenantId).forEach(g -> all.put(g.getId(), g));
        return all;
    }

    private static LedgerGroup group(Map<UUID, LedgerGroup> all, UUID id) {
        LedgerGroup group = all.get(id);
        if (group == null) {
            throw groupNotFound();
        }
        return group;
    }

    private static LedgerGroup own(Map<UUID, LedgerGroup> all, UUID id) {
        LedgerGroup group = group(all, id);
        if (group.isSystem()) {
            throw AccountingErrors.conflict("ACCOUNTING_GROUP_IS_SYSTEM",
                    "This group belongs to the chart of accounts. It can only be renamed.");
        }
        return group;
    }

    private LedgerAccount ledger(UUID tenantId, UUID id) {
        return ledgers.findForUpdate(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_LEDGER_NOT_FOUND", "That ledger does not exist."));
    }

    private LedgerGroupResponse response(LedgerGroup group) {
        int parties = ledgers.countPartyLedgers(group.getTenantId()).stream()
                .filter(c -> c.getGroupId().equals(group.getId())).mapToInt(c -> (int) c.getLedgers()).sum();
        return mapper.toResponse(group, parties);
    }

    private void renamed(UUID id, String before, String name) {
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, id, "Renamed " + before + " to " + name)
                .before(Map.of("name", before)).after(Map.of("name", name)));
    }

    private static Map<String, Object> opening(LedgerAccount ledger) {
        return Map.of("amount", Decimals.fixed(ledger.getOpeningBalance(), 2),
                "side", String.valueOf(ledger.getOpeningSide()));
    }

    private static UUID user() {
        return TenantContext.userId().orElse(null);
    }

    private static String clean(String text) {
        String name = text == null ? "" : SearchText.tidy(text);
        if (name.isEmpty() || name.length() > NAME_MAX || CONTROL.matcher(name).find()) {
            throw AccountingErrors.invalid("ACCOUNTING_LEDGER_NAME_INVALID", "Enter a name of up to 120 characters.",
                    "name");
        }
        return name;
    }

    private static MarunthagamException groupNotFound() {
        return AccountingErrors.notFound("ACCOUNTING_GROUP_NOT_FOUND", "That group does not exist.");
    }

    private static MarunthagamException nameTaken() {
        return AccountingErrors.conflict("ACCOUNTING_LEDGER_NAME_TAKEN", "There is already one with this name.")
                .setProperty("field", "name");
    }

    private static MarunthagamException partyLedger(String message) {
        return AccountingErrors.conflict("ACCOUNTING_LEDGER_IS_PARTY", message);
    }
}
