package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.repository.BooksReportQueries;
import com.setupsworks.marunthagam.modules.accounting.repository.JournalStore;
import com.setupsworks.marunthagam.modules.accounting.repository.JournalStore.Entry;
import com.setupsworks.marunthagam.modules.accounting.repository.JournalStore.Ledger;
import com.setupsworks.marunthagam.modules.accounting.repository.JournalStore.Template;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manual vouchers (ACX-01, /finance/journal): a journal, a contra (cash and bank), a receipt or a payment voucher typed by an accountant, with narration templates. Reading
 * needs accounting.journal.view, everything else accounting.journal.manage. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): lines are Dr / Cr amounts on ledgers of the
 * business's chart with total Dr = total Cr; a journal touches no cash or bank ledger; a contra is one Dr and one Cr, both cash or bank ledgers, different ones; a receipt
 * voucher debits cash or bank and credits other ledgers; a payment voucher credits cash or bank and debits other ledgers; a supplier's or customer's own ledger is not used here
 * (receipts, payments, notes and adjustments keep the parties right); a ledger is not on both sides; the date is not in the future and in a financial year; the number is the
 * branch's JNL / CTR / RVC / PVC series; the id is the client's, so a repeat returns the same voucher; a voucher is never edited, it is reversed with a reason (a mirror
 * voucher); a locked period refuses both (PLT-23).
 */
@Service
public class JournalService {

    public static final String VIEW = "accounting.journal.view";
    public static final String MANAGE = "accounting.journal.manage";
    static final String SOURCE = "JOURNAL_ENTRY";
    static final int LINES_MAX = 200;
    static final int PAGE_MAX = 100;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal LIMIT = new BigDecimal("9999999999999.99");

    @Schema(name = "JournalLedger")
    public record LedgerView(UUID id, String code, String name, String kind, boolean money) {
    }

    @Schema(name = "JournalTemplate")
    public record TemplateView(UUID id, String kind, String name, String text, boolean active, long version) {
    }

    @Schema(name = "JournalBranch")
    public record BranchView(UUID id, String name) {
    }

    @Schema(name = "JournalOptions")
    public record Options(List<String> kinds, List<BranchView> branches, List<LedgerView> ledgers, List<TemplateView> templates, int linesMax, int narrationMax, int referenceMax) {
    }

    @Schema(name = "JournalSummary")
    public record Summary(UUID id, String kind, String docNo, LocalDate date, String branchName, String narration, String reference, String amount, int lines, String status, long version) {
    }

    @Schema(name = "JournalPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "JournalLine")
    public record LineView(UUID ledgerId, String ledgerName, String debit, String credit) {
    }

    @Schema(name = "JournalDetail")
    public record Detail(Summary voucher, UUID branchId, String reverseReason, List<LineView> lines) {
    }

    @Schema(name = "JournalLineRequest")
    public record LineInput(UUID ledgerId, String side, String amount) {
    }

    @Schema(name = "JournalRequest")
    public record Input(UUID id, UUID branchId, String kind, LocalDate date, String narration, String reference, List<LineInput> lines) {
    }

    @Schema(name = "JournalTemplateRequest")
    public record TemplateInput(String kind, String name, String text, Boolean active) {
    }

    /** {@code replayed}: the same id was posted before with the same content. */
    public record Posted(Detail detail, boolean replayed) {
    }

    private final JournalStore store;
    private final VoucherStore vouchers;
    private final BooksReportQueries money;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    JournalService(JournalStore store, VoucherStore vouchers, BooksReportQueries money, BranchDirectory branches, FinancialYearLookup years, NumberSeriesFacade numbers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.vouchers = vouchers;
        this.money = money;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ options, list, detail

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new Options(List.of("JOURNAL", "CONTRA", "RECEIPT", "PAYMENT"), branches.branches(tenantId).stream().map(b -> new BranchView(b.id(), b.name())).toList(),
                store.ledgers(tenantId, moneyIds(tenantId)).stream().filter(l -> !l.party()).map(l -> new LedgerView(l.id(), l.code(), l.name(), l.kind(), l.money())).toList(),
                store.templates(tenantId).stream().filter(JournalStore.Template::active).map(JournalService::view).toList(), LINES_MAX, 200, 60);
    }

    @Transactional(readOnly = true)
    public Page list(String kind, String status, String q, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String k = kind == null || kind.isBlank() || kind.equalsIgnoreCase("ALL") ? null : kind(kind);
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("POSTED") && !st.equals("REVERSED")) {
            throw bad("ACCOUNTING_JOURNAL_STATUS_INVALID", "Status must be POSTED, REVERSED or ALL.", "status");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw bad("ACCOUNTING_JOURNAL_SEARCH_TOO_SHORT", "Type at least 2 letters to search.", "q");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw bad("ACCOUNTING_RANGE_INVALID", "The From date must be on or before the To date.", "from");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        long total = store.count(tenantId, k, st, like, from, to);
        long offset = (long) page * sz;
        List<Summary> rows = offset >= total ? List.of() : store.list(tenantId, k, st, like, from, to, (int) offset, sz).stream().map(JournalService::summary).toList();
        return new Page(rows, page, sz, total, (int) ((total + sz - 1) / sz));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        return detail(TenantContext.requireTenantId(), find(TenantContext.requireTenantId(), id, false));
    }

    // ------------------------------------------------------------------ post and reverse

    @Transactional
    public Posted post(Input in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null) {
            throw bad("ACCOUNTING_JOURNAL_ID_REQUIRED", "Send an id for this voucher (a new UUID).", "id");
        }
        String kind = kind(in.kind());
        String narration = in.narration() == null ? "" : in.narration().strip().replaceAll("\\s+", " ");
        if (narration.isEmpty() || narration.length() > 200 || CONTROL.matcher(narration).find()) {
            throw bad("ACCOUNTING_NARRATION_INVALID", "Write a narration of up to 200 characters, on one line.", "narration");
        }
        String reference = in.reference() == null || in.reference().isBlank() ? null : in.reference().strip().replaceAll("\\s+", " ");
        if (reference != null && (reference.length() > 60 || CONTROL.matcher(reference).find())) {
            throw bad("ACCOUNTING_REFERENCE_INVALID", "Keep the reference to 60 characters, on one line.", "reference");
        }
        if (in.date() == null || in.date().isAfter(LocalDate.now(clock.withZone(ZONE)))) {
            throw bad("ACCOUNTING_DATE_INVALID", "The date can't be in the future.", "date");
        }
        List<LineInput> lines = in.lines() == null ? List.of() : in.lines();
        if (lines.size() < 2 || lines.size() > LINES_MAX) {
            throw bad("ACCOUNTING_JOURNAL_LINES_INVALID", "A voucher has 2 to " + LINES_MAX + " lines.", "lines");
        }
        List<VoucherStore.Entry> entries = new ArrayList<>();
        BigDecimal dr = BigDecimal.ZERO;
        BigDecimal cr = BigDecimal.ZERO;
        Set<UUID> moneyLedgers = moneyIds(tenantId);
        Map<UUID, Ledger> chart = store.ledgers(tenantId, moneyLedgers).stream().collect(Collectors.toMap(Ledger::id, l -> l));
        Set<UUID> debited = new HashSet<>();
        Set<UUID> credited = new HashSet<>();
        int drLines = 0;
        int crLines = 0;
        int drMoney = 0;
        int crMoney = 0;
        for (int i = 0; i < lines.size(); i++) {
            LineInput l = lines.get(i);
            String at = "lines[" + i + "].";
            Ledger ledger = l.ledgerId() == null ? null : chart.get(l.ledgerId());
            if (ledger == null) {
                throw bad("ACCOUNTING_JOURNAL_LEDGER_INVALID", "Choose a ledger from your chart.", at + "ledgerId");
            }
            if (ledger.party()) {
                throw bad("ACCOUNTING_JOURNAL_PARTY_LEDGER", ledger.name() + " is a customer's or supplier's own ledger. Use receipts, payments, notes or adjustments so their outstanding stays right.", at + "ledgerId");
            }
            String side = l.side() == null ? "" : l.side().trim().toUpperCase(Locale.ROOT);
            if (!side.equals("DR") && !side.equals("CR")) {
                throw bad("ACCOUNTING_JOURNAL_SIDE_INVALID", "Choose Dr or Cr.", at + "side");
            }
            BigDecimal amount = amount(l.amount(), at + "amount");
            if (side.equals("DR")) {
                dr = dr.add(amount);
                drLines++;
                drMoney += ledger.money() ? 1 : 0;
                debited.add(ledger.id());
            } else {
                cr = cr.add(amount);
                crLines++;
                crMoney += ledger.money() ? 1 : 0;
                credited.add(ledger.id());
            }
            entries.add(new VoucherStore.Entry(ledger.id(), side, amount));
        }
        if (dr.compareTo(cr) != 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_JOURNAL_UNBALANCED", "Debits " + money(dr) + " and credits " + money(cr) + " must be equal.").setProperty("field", "lines");
        }
        if (drLines == 0 || crLines == 0) {
            throw bad("ACCOUNTING_JOURNAL_LINES_INVALID", "A voucher needs at least one debit and one credit.", "lines");
        }
        if (debited.stream().anyMatch(credited::contains)) {
            throw bad("ACCOUNTING_JOURNAL_SAME_LEDGER", "A ledger can't be on both sides of one voucher.", "lines");
        }
        switch (kind) {
            case "JOURNAL" -> {
                if (drMoney + crMoney > 0) {
                    throw bad("ACCOUNTING_JOURNAL_MONEY_LEDGER", "A journal doesn't touch cash or bank ledgers. Use a contra, receipt or payment voucher.", "lines");
                }
            }
            case "CONTRA" -> {
                if (drLines != 1 || crLines != 1 || drMoney != 1 || crMoney != 1) {
                    throw bad("ACCOUNTING_CONTRA_INVALID", "A contra moves money between two cash or bank ledgers: one debit and one credit, both cash or bank.", "lines");
                }
            }
            case "RECEIPT" -> {
                if (drMoney != drLines || crMoney > 0) {
                    throw bad("ACCOUNTING_RECEIPT_INVALID", "A receipt voucher debits cash or bank ledgers and credits other ledgers.", "lines");
                }
            }
            default -> {
                if (crMoney != crLines || drMoney > 0) {
                    throw bad("ACCOUNTING_PAYMENT_INVALID", "A payment voucher credits cash or bank ledgers and debits other ledgers.", "lines");
                }
            }
        }
        String hash = hash(kind, in.date(), narration, reference, in.branchId(), entries);
        var earlier = store.find(tenantId, in.id(), false);
        if (earlier.isPresent()) {
            if (!earlier.get().payloadHash().equals(hash)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_JOURNAL_ID_REUSED", "This id was already used for a different voucher.");
            }
            return new Posted(detail(tenantId, earlier.get()), true);
        }
        UUID branch = branch(tenantId, in.branchId());
        var fy = years.forBranchOn(branch, in.date()).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_NO_FINANCIAL_YEAR", "There is no financial year for this date. Ask the owner to set up the books."));
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        String docNo = numbers.next(branch, docType(kind), fy.id(), null).number();
        // The books first: a locked period (or a missing ledger) refuses here and nothing of the document remains.
        UUID voucher = vouchers.insert(tenantId, branch, voucherType(kind), in.date(), SOURCE, in.id(), docNo + " " + narration.substring(0, Math.min(narration.length(), 190 - docNo.length())), entries, userId, now);
        store.insert(tenantId, in.id(), branch, fy.id(), kind, docNo, in.date(), narration, reference, dr, entries.size(), hash, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.JOURNAL, in.id(), "Posted " + kind.toLowerCase(Locale.ROOT) + " voucher " + docNo + " of " + money(dr)).after(Map.of("kind", kind, "amount", money(dr), "lines", entries.size())));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, docNo + " " + narration).after(Map.of("type", voucherType(kind), "lines", entries.size())));
        return new Posted(detail(tenantId, find(tenantId, in.id(), false)), false);
    }

    @Transactional
    public Detail reverse(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Entry e = find(tenantId, id, true);
        if (Versions.fromIfMatch(ifMatch) != e.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"POSTED".equals(e.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_JOURNAL_ALREADY_REVERSED", "This voucher is already reversed.");
        }
        String reason = reasonText == null ? "" : reasonText.strip().replaceAll("\\s+", " ");
        if (reason.isEmpty() || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw bad("ACCOUNTING_REVERSAL_REASON", "Say why it is reversed, in up to 200 characters.", "reason");
        }
        var original = vouchers.find(tenantId, SOURCE, id, voucherType(e.kind())).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_JOURNAL_NOT_FOUND", "This voucher doesn't exist."));
        List<VoucherStore.Entry> flipped = vouchers.entries(tenantId, original.id()).stream().map(x -> new VoucherStore.Entry(x.ledgerId(), "DR".equals(x.side()) ? "CR" : "DR", x.amount())).toList();
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        UUID mirror = vouchers.insert(tenantId, e.branchId(), voucherType(e.kind()) + "_REVERSAL", LocalDate.now(clock.withZone(ZONE)), SOURCE, id, "Reversal of " + e.docNo(), flipped, userId, now);
        store.reverse(tenantId, id, reason, userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.JOURNAL, id, "Reversed " + e.kind().toLowerCase(Locale.ROOT) + " voucher " + e.docNo() + ": " + reason).before(Map.of("status", "POSTED")).after(Map.of("status", "REVERSED", "reason", reason)));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, mirror, "Reversal of " + e.docNo()).after(Map.of("type", voucherType(e.kind()) + "_REVERSAL", "lines", flipped.size())));
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ narration templates

    @Transactional(readOnly = true)
    public List<TemplateView> templates() {
        permissions.require(VIEW);
        return store.templates(TenantContext.requireTenantId()).stream().map(JournalService::view).toList();
    }

    @Transactional
    public TemplateView addTemplate(TemplateInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String[] v = templateFields(tenantId, in, null);
        UUID id = store.insertTemplate(tenantId, v[0], v[1], v[2], TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.JOURNAL, id, "Added narration template " + v[1]).after(Map.of("name", v[1])));
        return view(store.template(tenantId, id, false).orElseThrow());
    }

    @Transactional
    public TemplateView updateTemplate(UUID id, TemplateInput in, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Template before = store.template(tenantId, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_TEMPLATE_NOT_FOUND", "This template doesn't exist."));
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String[] v = templateFields(tenantId, in, id);
        boolean active = in.active() == null ? before.active() : in.active();
        store.updateTemplate(tenantId, id, v[0], v[1], v[2], active, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.JOURNAL, id, "Changed narration template " + v[1]).before(Map.of("name", before.name())).after(Map.of("name", v[1], "active", active)));
        return view(store.template(tenantId, id, false).orElseThrow());
    }

    private String[] templateFields(UUID tenantId, TemplateInput in, UUID except) {
        String kind = in.kind() == null || in.kind().isBlank() ? null : kind(in.kind());
        String name = in.name() == null ? "" : in.name().strip().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 60 || CONTROL.matcher(name).find()) {
            throw bad("ACCOUNTING_TEMPLATE_NAME_INVALID", "Enter a name of up to 60 characters.", "name");
        }
        String text = in.text() == null ? "" : in.text().strip().replaceAll("\\s+", " ");
        if (text.isEmpty() || text.length() > 200 || CONTROL.matcher(text).find()) {
            throw bad("ACCOUNTING_TEMPLATE_TEXT_INVALID", "Write the narration, up to 200 characters, on one line.", "text");
        }
        if (store.templateNameTaken(tenantId, name, except)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_TEMPLATE_NAME_TAKEN", "There is already a template with this name.").setProperty("field", "name");
        }
        return new String[] { kind, name, text };
    }

    // ------------------------------------------------------------------ helpers

    private Set<UUID> moneyIds(UUID tenantId) {
        Set<UUID> ids = new HashSet<>();
        money.ledgers(tenantId, BooksReportService.CASH).forEach(l -> ids.add(l.id()));
        money.ledgers(tenantId, BooksReportService.BANK).forEach(l -> ids.add(l.id()));
        return ids;
    }

    private UUID branch(UUID tenantId, UUID branchId) {
        var all = branches.branches(tenantId);
        if (branchId != null) {
            return all.stream().filter(b -> b.id().equals(branchId)).findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_BRANCH_NOT_FOUND", "This branch doesn't exist.")).id();
        }
        if (all.size() == 1) {
            return all.get(0).id();
        }
        throw bad("ACCOUNTING_BRANCH_REQUIRED", "Choose the branch.", "branchId");
    }

    private Entry find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_JOURNAL_NOT_FOUND", "This voucher doesn't exist."));
    }

    private Detail detail(UUID tenantId, Entry e) {
        UUID voucher = vouchers.find(tenantId, SOURCE, e.id(), voucherType(e.kind())).map(VoucherStore.Voucher::id).orElseThrow();
        List<LineView> lines = store.lines(tenantId, voucher).stream().map(l -> new LineView(l.ledgerId(), l.ledgerName(), "DR".equals(l.side()) ? money(l.amount()) : null, "CR".equals(l.side()) ? money(l.amount()) : null)).toList();
        return new Detail(summary(e), e.branchId(), e.reverseReason(), lines);
    }

    private static Summary summary(Entry e) {
        return new Summary(e.id(), e.kind(), e.docNo(), e.date(), e.branchName(), e.narration(), e.reference(), money(e.amount()), e.lines(), e.status(), e.version());
    }

    private static TemplateView view(Template t) {
        return new TemplateView(t.id(), t.kind(), t.name(), t.text(), t.active(), t.version());
    }

    private static String kind(String text) {
        String k = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        if (!List.of("JOURNAL", "CONTRA", "RECEIPT", "PAYMENT").contains(k)) {
            throw bad("ACCOUNTING_JOURNAL_KIND_INVALID", "Choose journal, contra, receipt or payment.", "kind");
        }
        return k;
    }

    private static String voucherType(String kind) {
        return switch (kind) {
            case "RECEIPT" -> "RECEIPT_VOUCHER";
            case "PAYMENT" -> "PAYMENT_VOUCHER";
            default -> kind;
        };
    }

    private static String docType(String kind) {
        return switch (kind) {
            case "JOURNAL" -> "JNL";
            case "CONTRA" -> "CTR";
            case "RECEIPT" -> "RVC";
            default -> "PVC";
        };
    }

    private static BigDecimal amount(String text, String field) {
        try {
            BigDecimal a = new BigDecimal(text == null ? "" : text.trim());
            if (a.signum() > 0 && a.scale() <= 2 && a.compareTo(LIMIT) <= 0) {
                return a.setScale(2, RoundingMode.UNNECESSARY);
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw bad("ACCOUNTING_AMOUNT_INVALID", "Enter an amount above 0 with up to 2 decimals.", field);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String hash(String kind, LocalDate date, String narration, String reference, UUID branch, List<VoucherStore.Entry> entries) {
        StringBuilder sb = new StringBuilder(kind).append('|').append(date).append('|').append(narration).append('|').append(reference).append('|').append(branch);
        entries.forEach(e -> sb.append('|').append(e.ledgerId()).append(e.side()).append(e.amount().toPlainString()));
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
