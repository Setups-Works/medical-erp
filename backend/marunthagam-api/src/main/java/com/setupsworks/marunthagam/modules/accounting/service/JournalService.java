package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.function.Function;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.JournalEntry;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.NarrationTemplate;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.dto.request.JournalRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.NarrationTemplateRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalOptionsResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalPageResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.NarrationTemplateResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.JournalMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.JournalEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.NarrationTemplateRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manual vouchers (ACX-01, /finance/journal): a journal, a contra (cash and bank), a receipt or a payment voucher typed by an accountant, with narration templates. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): lines are Dr / Cr amounts on ledgers of the
 * business's chart with total Dr = total Cr; a journal touches no cash or bank ledger; a contra is one Dr and one Cr, both cash or bank ledgers, different ones; a receipt
 * voucher debits cash or bank and credits other ledgers; a payment voucher credits cash or bank and debits other ledgers; a supplier's or customer's own ledger is not used here
 * (receipts, payments, notes and adjustments keep the parties right); a ledger is not on both sides; the date is not in the future and in a financial year; the number is the
 * branch's JNL / CTR / RVC / PVC series; the id is the client's, so a repeat returns the same voucher; a voucher is never edited, it is reversed with a reason (a mirror
 * voucher); a locked period refuses both (PLT-23).
 */
@Service
public class JournalService {

    private static final String SOURCE = "JOURNAL_ENTRY";
    private static final int LINES_MAX = 200;
    private static final int NARRATION_MAX = 200;
    private static final int REFERENCE_MAX = 60;
    private static final int TEMPLATE_NAME_MAX = 60;
    /** The books' narration is the number and as much of the narration as fits. */
    private static final int VOUCHER_NARRATION_MAX = 190;
    private static final LocalDate ANY_START = LocalDate.of(1900, 1, 1);
    private static final LocalDate ANY_END = LocalDate.of(9999, 12, 31);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal LIMIT = new BigDecimal("9999999999999.99");

    /** {@code replayed}: the same id was posted before with the same content. */
    public record Posted(JournalResponse voucher, boolean replayed) {
    }

    private final JournalEntryRepository journals;
    private final NarrationTemplateRepository templates;
    private final LedgerAccountRepository ledgers;
    private final VoucherEntryRepository entries;
    private final VoucherBook vouchers;
    private final DocumentNumbers numbers;
    private final BranchDirectory branches;
    private final JournalMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    JournalService(JournalEntryRepository journals, NarrationTemplateRepository templates,
            LedgerAccountRepository ledgers, VoucherEntryRepository entries, VoucherBook vouchers,
            DocumentNumbers numbers, BranchDirectory branches, JournalMapper mapper, AuditRecorder audit, Clock clock) {
        this.journals = journals;
        this.templates = templates;
        this.ledgers = ledgers;
        this.entries = entries;
        this.vouchers = vouchers;
        this.numbers = numbers;
        this.branches = branches;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ options, list, detail

    @Transactional(readOnly = true)
    public JournalOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> money = moneyIds(tenantId);
        return new JournalOptionsResponse(JournalRules.KINDS,
                branches.open(tenantId).stream().map(mapper::toBranch).toList(),
                ledgers.findByTenantIdAndPartyIdIsNullOrderByNameAscCodeAsc(tenantId, Limit.unlimited()).stream()
                        .map(l -> mapper.toLedger(l, money.contains(l.getId()))).toList(),
                templates.findAllByName(tenantId).stream().filter(NarrationTemplate::isActive).map(mapper::toTemplate)
                        .toList(),
                LINES_MAX, NARRATION_MAX, REFERENCE_MAX);
    }

    @Transactional(readOnly = true)
    public JournalPageResponse list(String kind, String status, String q, LocalDate from, LocalDate to, int page,
            int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String wantedKind = isAll(kind) ? "" : kind(kind);
        String wantedStatus = isAll(status) ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!List.of("", "POSTED", "REVERSED").contains(wantedStatus)) {
            throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_STATUS_INVALID",
                    "Status must be POSTED, REVERSED or ALL.", "status");
        }
        String search = q == null ? "" : SearchText.tidy(q);
        if (search.length() == 1) {
            throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_SEARCH_TOO_SHORT", "Type at least 2 letters to search.",
                    "q");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw AccountingErrors.invalid("ACCOUNTING_RANGE_INVALID",
                    "The From date must be on or before the To date.", "from");
        }
        Page<JournalEntry> found = journals.search(tenantId, wantedKind, wantedStatus, SearchText.contains(search),
                from == null ? ANY_START : from, to == null ? ANY_END : to, Paging.at(page, size));
        Map<UUID, String> names = numbers.branchNames(tenantId);
        return new JournalPageResponse(
                found.map(j -> mapper.toSummary(j, names.get(j.getBranchId()))).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    private static boolean isAll(String filter) {
        return filter == null || filter.isBlank() || filter.equalsIgnoreCase("ALL");
    }

    @Transactional(readOnly = true)
    public JournalResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return response(journals.findByTenantIdAndId(tenantId, id).orElseThrow(JournalService::notFound));
    }

    // ------------------------------------------------------------------ post and reverse

    @Transactional
    public Posted post(JournalRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        if (r.id() == null) {
            throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_ID_REQUIRED",
                    "Send an id for this voucher (a new UUID).", "id");
        }
        String kind = kind(r.kind());
        String narration = oneLine(r.narration(), NARRATION_MAX, "ACCOUNTING_NARRATION_INVALID",
                "Write a narration of up to 200 characters, on one line.", "narration");
        String reference = r.reference() == null || r.reference().isBlank() ? null : oneLine(r.reference(),
                REFERENCE_MAX, "ACCOUNTING_REFERENCE_INVALID", "Keep the reference to 60 characters, on one line.",
                "reference");
        if (r.date() == null || r.date().isAfter(today())) {
            throw AccountingErrors.invalid("ACCOUNTING_DATE_INVALID", "The date can't be in the future.", "date");
        }
        List<JournalRules.Line> lines = lines(tenantId, r.lines() == null ? List.of() : r.lines());
        JournalRules.check(kind, lines);
        List<Entry> posted = lines.stream().map(JournalRules.Line::entry).toList();
        String hash = hash(kind, r.date(), narration, reference, r.branchId(), posted);
        Optional<JournalEntry> earlier = journals.findByTenantIdAndId(tenantId, r.id());
        if (earlier.isPresent()) {
            if (!earlier.get().getPayloadHash().equals(hash)) {
                throw AccountingErrors.conflict("ACCOUNTING_JOURNAL_ID_REUSED",
                        "This id was already used for a different voucher.");
            }
            return new Posted(response(earlier.get()), true);
        }
        UUID branch = numbers.branch(tenantId, r.branchId()).orElseThrow(() ->
                AccountingErrors.invalid("ACCOUNTING_BRANCH_REQUIRED", "Choose the branch.", "branchId"));
        DocumentNumbers.Numbered number = numbers.next(branch, JournalRules.docType(kind), r.date());
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        String type = JournalRules.voucherType(kind);
        String docNo = number.docNo();
        // The books first: a locked period (or a missing ledger) refuses here and nothing of the document remains.
        UUID voucher = vouchers.insert(tenantId, branch, type, r.date(), SOURCE, r.id(), docNo + " "
                + narration.substring(0, Math.min(narration.length(), VOUCHER_NARRATION_MAX - docNo.length())), posted,
                userId, now);
        BigDecimal total = JournalRules.total(lines, true);
        JournalEntry journal = journals.saveAndFlush(new JournalEntry(r.id(), tenantId, branch, number.yearId(), kind,
                docNo, r.date(), narration, reference, total, posted.size(), hash, userId, now));
        String amount = AmountText.two(total);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.JOURNAL, r.id(),
                "Posted " + kind.toLowerCase(Locale.ROOT) + " voucher " + docNo + " of " + amount)
                .after(Map.of("kind", kind, "amount", amount, "lines", posted.size())));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, docNo + " " + narration)
                .after(Map.of("type", type, "lines", posted.size())));
        return new Posted(response(journal), false);
    }

    /** The lines with their ledgers; the first wrong one is refused by its place. */
    private List<JournalRules.Line> lines(UUID tenantId, List<JournalRequest.Line> asked) {
        if (asked.size() < 2 || asked.size() > LINES_MAX) {
            throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_LINES_INVALID",
                    "A voucher has 2 to " + LINES_MAX + " lines.", "lines");
        }
        Set<UUID> money = moneyIds(tenantId);
        Map<UUID, LedgerAccount> chart = ledgers.findByTenantIdAndIdIn(tenantId, asked.stream()
                .map(JournalRequest.Line::ledgerId).filter(Objects::nonNull).toList()).stream()
                .collect(Collectors.toMap(LedgerAccount::getId, Function.identity()));
        List<JournalRules.Line> lines = new ArrayList<>();
        for (int i = 0; i < asked.size(); i++) {
            JournalRequest.Line line = asked.get(i);
            String at = "lines[" + i + "].";
            LedgerAccount ledger = line.ledgerId() == null ? null : chart.get(line.ledgerId());
            if (ledger == null) {
                throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_LEDGER_INVALID", "Choose a ledger from your chart.",
                        at + "ledgerId");
            }
            if (ledger.isParty()) {
                throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_PARTY_LEDGER", ledger.getName()
                        + " is a customer's or supplier's own ledger. Use receipts, payments, notes or adjustments so "
                        + "their outstanding stays right.", at + "ledgerId");
            }
            String side = line.side() == null ? "" : line.side().trim().toUpperCase(Locale.ROOT);
            if (!side.equals("DR") && !side.equals("CR")) {
                throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_SIDE_INVALID", "Choose Dr or Cr.", at + "side");
            }
            lines.add(new JournalRules.Line(new Entry(ledger.getId(), side, amount(line.amount(), at + "amount")),
                    money.contains(ledger.getId())));
        }
        return lines;
    }

    @Transactional
    public JournalResponse reverse(UUID id, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        JournalEntry journal = journals.findForUpdate(tenantId, id).orElseThrow(JournalService::notFound);
        if (journal.getVersion() != version) {
            throw AccountingErrors.changedMeanwhile();
        }
        if (!journal.isPosted()) {
            throw AccountingErrors.conflict("ACCOUNTING_JOURNAL_ALREADY_REVERSED", "This voucher is already reversed.");
        }
        String reason = oneLine(reasonText, NARRATION_MAX, "ACCOUNTING_REVERSAL_REASON",
                "Say why it is reversed, in up to 200 characters.", "reason");
        String type = JournalRules.voucherType(journal.getKind());
        List<Entry> mirror = vouchers.mirror(tenantId, SOURCE, id, type).orElseThrow(JournalService::notFound);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        UUID voucher = vouchers.insert(tenantId, journal.getBranchId(), type + Voucher.REVERSAL, today(), SOURCE, id,
                "Reversal of " + journal.getDocNo(), mirror, userId, now);
        journal.reverse(reason, userId, now);
        journals.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.JOURNAL, id, "Reversed "
                + journal.getKind().toLowerCase(Locale.ROOT) + " voucher " + journal.getDocNo() + ": " + reason)
                .before(Map.of("status", "POSTED")).after(Map.of("status", "REVERSED", "reason", reason)));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher,
                "Reversal of " + journal.getDocNo())
                .after(Map.of("type", type + Voucher.REVERSAL, "lines", mirror.size())));
        return response(journal);
    }

    // ------------------------------------------------------------------ narration templates

    @Transactional(readOnly = true)
    public List<NarrationTemplateResponse> templates() {
        return templates.findAllByName(TenantContext.requireTenantId()).stream().map(mapper::toTemplate).toList();
    }

    @Transactional
    public NarrationTemplateResponse addTemplate(NarrationTemplateRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        String kind = templateKind(r);
        String name = templateName(tenantId, r, null);
        NarrationTemplate template = templates.saveAndFlush(new NarrationTemplate(tenantId, kind, name, templateText(r),
                TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.JOURNAL, template.getId(),
                "Added narration template " + name).after(Map.of("name", name)));
        return mapper.toTemplate(template);
    }

    @Transactional
    public NarrationTemplateResponse updateTemplate(UUID id, NarrationTemplateRequest r, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        NarrationTemplate template = templates.findForUpdate(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_TEMPLATE_NOT_FOUND", "This template doesn't exist."));
        if (template.getVersion() != version) {
            throw AccountingErrors.changedMeanwhile();
        }
        String kind = templateKind(r);
        String name = templateName(tenantId, r, id);
        String before = template.getName();
        template.change(kind, name, templateText(r), r.active() == null ? template.isActive() : r.active(),
                TenantContext.userId().orElse(null), clock.instant());
        templates.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.JOURNAL, id, "Changed narration template " + name)
                .before(Map.of("name", before)).after(Map.of("name", name, "active", template.isActive())));
        return mapper.toTemplate(template);
    }

    private static String templateKind(NarrationTemplateRequest r) {
        return r.kind() == null || r.kind().isBlank() ? null : kind(r.kind());
    }

    private static String templateText(NarrationTemplateRequest r) {
        return oneLine(r.text(), NARRATION_MAX, "ACCOUNTING_TEMPLATE_TEXT_INVALID",
                "Write the narration, up to 200 characters, on one line.", "text");
    }

    private String templateName(UUID tenantId, NarrationTemplateRequest r, UUID except) {
        String name = oneLine(r.name(), TEMPLATE_NAME_MAX, "ACCOUNTING_TEMPLATE_NAME_INVALID",
                "Enter a name of up to 60 characters.", "name");
        templateText(r);
        if (templates.findByTenantIdAndNameIgnoreCase(tenantId, name).filter(t -> !t.getId().equals(except))
                .isPresent()) {
            throw AccountingErrors.conflict("ACCOUNTING_TEMPLATE_NAME_TAKEN",
                    "There is already a template with this name.").setProperty("field", "name");
        }
        return name;
    }

    // ------------------------------------------------------------------ helpers

    private Set<UUID> moneyIds(UUID tenantId) {
        return ledgers.findUnder(tenantId, SystemGroups.MONEY).stream().map(MoneyLedger::getId)
                .collect(Collectors.toSet());
    }

    private JournalResponse response(JournalEntry journal) {
        UUID tenantId = journal.getTenantId();
        UUID voucher = vouchers.find(tenantId, SOURCE, journal.getId(), JournalRules.voucherType(journal.getKind()))
                .orElseThrow().getId();
        return new JournalResponse(
                mapper.toSummary(journal, numbers.branchNames(tenantId).get(journal.getBranchId())),
                journal.getBranchId(), journal.getReverseReason(),
                entries.findLines(tenantId, voucher).stream().map(mapper::toLine).toList());
    }

    private static String kind(String text) {
        String kind = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        if (!JournalRules.KINDS.contains(kind)) {
            throw AccountingErrors.invalid("ACCOUNTING_JOURNAL_KIND_INVALID",
                    "Choose journal, contra, receipt or payment.", "kind");
        }
        return kind;
    }

    private static String oneLine(String text, int max, String code, String message, String field) {
        String tidy = text == null ? "" : SearchText.tidy(text);
        if (tidy.isEmpty() || tidy.length() > max || CONTROL.matcher(tidy).find()) {
            throw AccountingErrors.invalid(code, message, field);
        }
        return tidy;
    }

    private static BigDecimal amount(String text, String field) {
        try {
            BigDecimal a = new BigDecimal(text == null ? "" : text.trim());
            if (a.signum() > 0 && a.scale() <= 2 && a.compareTo(LIMIT) <= 0) {
                return a.setScale(2, RoundingMode.UNNECESSARY);
            }
        } catch (NumberFormatException e) {
            // refused below, like any other wrong amount
        }
        throw AccountingErrors.invalid("ACCOUNTING_AMOUNT_INVALID", "Enter an amount above 0 with up to 2 decimals.",
                field);
    }

    /** Vouchers posted before keep their fingerprint, so the order and separators here must stay. */
    private static String hash(String kind, LocalDate date, String narration, String reference, UUID branch,
            List<Entry> entries) {
        StringBuilder content = new StringBuilder(kind).append('|').append(date).append('|').append(narration)
                .append('|').append(reference).append('|').append(branch);
        entries.forEach(e -> content.append('|').append(e.ledgerId()).append(e.side())
                .append(e.amount().toPlainString()));
        return Fingerprint.of(content.toString());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static MarunthagamException notFound() {
        return AccountingErrors.notFound("ACCOUNTING_JOURNAL_NOT_FOUND", "This voucher doesn't exist.");
    }
}
