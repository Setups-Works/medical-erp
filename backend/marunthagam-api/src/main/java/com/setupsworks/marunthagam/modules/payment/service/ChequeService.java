package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.repository.BankAccountRepository;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeStore;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeStore.Book;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeStore.Format;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeStore.Leaf;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cheque management (ACC-16): cheque books per bank account, the numbered leaves of each book, the print layout of a leaf, and the register of issued cheques.
 * Reading needs payment.cheque.view, everything that changes needs payment.cheque.manage. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): a book is a run
 * of leaf numbers (at most meno.payment.cheque.max-leaves, 200) with no number shared with another book of the same bank account; a leaf is UNUSED, then ISSUED
 * (payee, amount, a date from today up to max-post-dated-days ahead; the lowest unused leaf unless one is named; one cheque per supplier payment) and then CLEARED or
 * CANCELLED; an unused leaf can be VOIDed (spoiled or lost). Cancelled and void leaves stay in the book with their reason: a number is never reused. Every state change
 * is optimistic (If-Match) and audited; the issue takes an Idempotency-Key.
 */
@Service
public class ChequeService {

    public static final String VIEW = "payment.cheque.view";
    public static final String MANAGE = "payment.cheque.manage";
    static final List<String> DATE_FORMATS = List.of("DDMMYYYY", "DD-MM-YYYY", "DD/MM/YYYY");
    static final int PAGE_MAX = 100;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern MM = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    @Schema(name = "ChequeFormat")
    public record FormatView(UUID id, String name, String widthMm, String heightMm, String dateX, String dateY, String payeeX, String payeeY, String wordsX, String wordsY, String amountX, String amountY, String crossingX,
            String crossingY, String dateFormat, boolean active, long version) {
    }

    @Schema(name = "ChequeFormatRequest")
    public record FormatInput(String name, String widthMm, String heightMm, String dateX, String dateY, String payeeX, String payeeY, String wordsX, String wordsY, String amountX, String amountY, String crossingX,
            String crossingY, String dateFormat, Boolean active) {
    }

    @Schema(name = "ChequeBook")
    public record BookView(UUID id, UUID bankAccountId, String bankName, String accountLast4, UUID formatId, String formatName, String fromNo, String toNo, int leaves, long unused, long issued, long cleared, long cancelled,
            long voided, String nextLeaf, String status, long version) {
    }

    @Schema(name = "ChequeBookRequest")
    public record BookInput(UUID bankAccountId, UUID formatId, Integer fromNo, Integer toNo) {
    }

    @Schema(name = "ChequeLeaf")
    public record LeafView(UUID id, UUID bookId, String number, String status, String payee, String amount, LocalDate chequeDate, UUID supplierPaymentId, String memo, String reason, java.time.Instant issuedAt,
            java.time.Instant clearedAt, String bankName, String accountLast4, long version) {
    }

    @Schema(name = "ChequeBookDetail")
    public record BookDetail(BookView book, FormatView format, List<LeafView> leaves) {
    }

    @Schema(name = "ChequePrint")
    public record PrintView(LeafView leaf, FormatView format, String holderName) {
    }

    @Schema(name = "ChequeIssueRequest")
    public record IssueInput(Integer leafNo, String payee, String amount, LocalDate chequeDate, UUID supplierPaymentId, String memo) {
    }

    @Schema(name = "ChequeOptions")
    public record Options(int maxLeaves, int maxPostDatedDays, String maxAmount, List<String> dateFormats, int payeeMax, int reasonMax) {
    }

    @Schema(name = "ChequeRegister")
    public record Register(List<LeafView> items, long issued, long cleared, long cancelled, String outstandingAmount, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code replayed}: an earlier issue with the same Idempotency-Key was returned. */
    public record Issued(LeafView leaf, boolean replayed) {
    }

    private final ChequeStore store;
    private final BankAccountRepository banks;
    private final ChequeProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ChequeService(ChequeStore store, BankAccountRepository banks, ChequeProperties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.banks = banks;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ options and formats

    public Options options() {
        permissions.require(VIEW);
        return new Options(properties.maxLeaves(), properties.maxPostDatedDays(), properties.maxAmount(), DATE_FORMATS, 100, 200);
    }

    @Transactional
    public List<FormatView> formats() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (permissions.has(MANAGE)) {
            store.seedFormats(tenantId, TenantContext.userId().orElse(null), clock.instant());
        }
        return store.formats(tenantId).stream().map(ChequeService::view).toList();
    }

    @Transactional
    public FormatView addFormat(FormatInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Format f = parse(in, null);
        if (store.formatNameTaken(tenantId, f.name(), null)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_FORMAT_NAME_TAKEN", "There is already a format with this name.").setProperty("field", "name");
        }
        UUID id = store.insertFormat(tenantId, f, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE, id, "Added cheque format " + f.name()).after(Map.of("name", f.name())));
        return view(store.format(tenantId, id, false).orElseThrow());
    }

    @Transactional
    public FormatView updateFormat(UUID id, FormatInput in, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Format before = store.format(tenantId, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "CHEQUE_FORMAT_NOT_FOUND", "This format doesn't exist."));
        checkVersion(before.version(), ifMatch);
        Format f = parse(in, before.active());
        if (store.formatNameTaken(tenantId, f.name(), id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_FORMAT_NAME_TAKEN", "There is already a format with this name.").setProperty("field", "name");
        }
        store.updateFormat(tenantId, id, f, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CHEQUE, id, "Changed cheque format " + f.name()).before(Map.of("name", before.name())).after(Map.of("name", f.name(), "active", f.active())));
        return view(store.format(tenantId, id, false).orElseThrow());
    }

    private Format parse(FormatInput in, Boolean keepActive) {
        String name = in.name() == null ? "" : in.name().strip().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 80 || CONTROL.matcher(name).find()) {
            throw bad("CHEQUE_FORMAT_NAME_INVALID", "Enter a name of up to 80 characters.", "name");
        }
        BigDecimal w = mm(in.widthMm(), "widthMm", 50, 400);
        BigDecimal h = mm(in.heightMm(), "heightMm", 30, 200);
        BigDecimal[] p = { mm(in.dateX(), "dateX", 0, w), mm(in.dateY(), "dateY", 0, h), mm(in.payeeX(), "payeeX", 0, w), mm(in.payeeY(), "payeeY", 0, h), mm(in.wordsX(), "wordsX", 0, w), mm(in.wordsY(), "wordsY", 0, h),
                mm(in.amountX(), "amountX", 0, w), mm(in.amountY(), "amountY", 0, h), mm(in.crossingX(), "crossingX", 0, w), mm(in.crossingY(), "crossingY", 0, h) };
        String df = in.dateFormat() == null ? "" : in.dateFormat().trim();
        if (!DATE_FORMATS.contains(df)) {
            throw bad("CHEQUE_FORMAT_DATE_INVALID", "Choose how the date is printed.", "dateFormat");
        }
        return new Format(null, name, w, h, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], p[9], df, in.active() == null ? (keepActive == null || keepActive) : in.active(), 0);
    }

    private static BigDecimal mm(String text, String field, int min, int max) {
        return mm(text, field, BigDecimal.valueOf(min), BigDecimal.valueOf(max));
    }

    private static BigDecimal mm(String text, String field, int min, BigDecimal max) {
        return mm(text, field, BigDecimal.valueOf(min), max);
    }

    private static BigDecimal mm(String text, String field, BigDecimal min, BigDecimal max) {
        String t = text == null ? "" : text.trim();
        if (!MM.matcher(t).matches() || new BigDecimal(t).compareTo(min) < 0 || new BigDecimal(t).compareTo(max) > 0) {
            throw bad("CHEQUE_FORMAT_SIZE_INVALID", "Enter a measure in mm between " + min.stripTrailingZeros().toPlainString() + " and " + max.stripTrailingZeros().toPlainString() + ", up to 2 decimals.", field);
        }
        return new BigDecimal(t).setScale(2, RoundingMode.UNNECESSARY);
    }

    // ------------------------------------------------------------------ books

    @Transactional(readOnly = true)
    public List<BookView> books(String status) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("ACTIVE") && !st.equals("CLOSED")) {
            throw bad("CHEQUE_BOOK_STATUS_INVALID", "Status must be ACTIVE, CLOSED or ALL.", "status");
        }
        Map<UUID, long[]> counts = store.counts(tenantId);
        return store.books(tenantId, st).stream().map(b -> bookView(b, counts.getOrDefault(b.id(), new long[5]), store.leaves(tenantId, b.id()))).toList();
    }

    @Transactional
    public BookDetail addBook(BookInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.bankAccountId() == null) {
            throw bad("CHEQUE_BOOK_BANK_REQUIRED", "Choose the bank account.", "bankAccountId");
        }
        var bank = banks.findByTenantIdAndId(tenantId, in.bankAccountId()).orElseThrow(() -> bad("CHEQUE_BOOK_BANK_INVALID", "This bank account doesn't exist.", "bankAccountId"));
        if (!bank.isActive()) {
            throw bad("CHEQUE_BOOK_BANK_INVALID", "This bank account is switched off.", "bankAccountId");
        }
        Format format = in.formatId() == null ? null : store.format(tenantId, in.formatId(), false).orElse(null);
        if (format == null || !format.active()) {
            throw bad("CHEQUE_BOOK_FORMAT_INVALID", "Choose an active cheque format.", "formatId");
        }
        Integer from = in.fromNo();
        Integer to = in.toNo();
        if (from == null || to == null || from < 1 || to > 999_999_999) {
            throw bad("CHEQUE_BOOK_RANGE_INVALID", "Enter the first and last cheque numbers, from 1 to 999999999.", "fromNo");
        }
        if (to < from || to - from + 1 > properties.maxLeaves()) {
            throw bad("CHEQUE_BOOK_RANGE_INVALID", "A book has 1 to " + properties.maxLeaves() + " leaves: the last number can't be below the first.", "toNo");
        }
        if (store.rangeTaken(tenantId, in.bankAccountId(), from, to)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_BOOK_RANGE_TAKEN", "Some of these numbers are already in another cheque book of this account.").setProperty("field", "fromNo");
        }
        int digits = Math.max(6, String.valueOf(to).length());
        UUID id = store.insertBook(tenantId, in.bankAccountId(), in.formatId(), from, to, digits, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE, id, "Added cheque book " + pad(from, digits) + " to " + pad(to, digits) + " for the account ending " + bank.getDetails().last4())
                .after(Map.of("from", from, "to", to)));
        return detail(tenantId, id);
    }

    @Transactional(readOnly = true)
    public BookDetail book(UUID id) {
        permissions.require(VIEW);
        return detail(TenantContext.requireTenantId(), id);
    }

    @Transactional
    public BookDetail closeBook(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Book b = store.book(tenantId, id, true).orElseThrow(ChequeService::bookNotFound);
        checkVersion(b.version(), ifMatch);
        if ("CLOSED".equals(b.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_BOOK_CLOSED", "This book is already closed.");
        }
        store.closeBook(tenantId, id, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CHEQUE, id, "Closed cheque book " + pad(b.fromNo(), b.digits()) + " to " + pad(b.toNo(), b.digits())).before(Map.of("status", "ACTIVE")).after(Map.of("status", "CLOSED")));
        return detail(tenantId, id);
    }

    // ------------------------------------------------------------------ leaves

    /** Writes a cheque on the lowest unused leaf of the book (or the named one): payee, amount, date, and optionally the supplier payment it settles. */
    @Transactional
    public Issued issue(UUID bookId, IssueInput in, UUID key) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (key != null) {
            var earlier = store.byIdempotencyKey(tenantId, key);
            if (earlier.isPresent()) {
                if (!earlier.get().bookId().equals(bookId)) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH", "This Idempotency-Key was used for another cheque book.");
                }
                Book b = store.book(tenantId, bookId, false).orElseThrow(ChequeService::bookNotFound);
                return new Issued(leafView(earlier.get(), b.digits(), b.bankName(), b.last4()), true);
            }
        }
        Book book = store.book(tenantId, bookId, true).orElseThrow(ChequeService::bookNotFound);
        if ("CLOSED".equals(book.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_BOOK_CLOSED", "This book is closed. Add a new cheque book.");
        }
        String payee = in.payee() == null ? "" : in.payee().strip().replaceAll("\\s+", " ");
        if (payee.isEmpty() || payee.length() > 100 || CONTROL.matcher(payee).find()) {
            throw bad("CHEQUE_PAYEE_INVALID", "Enter the payee's name, up to 100 characters.", "payee");
        }
        BigDecimal amount = amount(in.amount());
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        if (in.chequeDate() == null || in.chequeDate().isBefore(today) || in.chequeDate().isAfter(today.plusDays(properties.maxPostDatedDays()))) {
            throw bad("CHEQUE_DATE_INVALID", "The cheque date is today or up to " + properties.maxPostDatedDays() + " days ahead.", "chequeDate");
        }
        String memo = in.memo() == null || in.memo().isBlank() ? null : in.memo().strip().replaceAll("\\s+", " ");
        if (memo != null && (memo.length() > 200 || CONTROL.matcher(memo).find())) {
            throw bad("CHEQUE_MEMO_INVALID", "Keep the note to 200 characters, on one line.", "memo");
        }
        if (in.supplierPaymentId() != null) {
            if (!store.paymentExists(tenantId, in.supplierPaymentId())) {
                throw bad("CHEQUE_PAYMENT_INVALID", "This supplier payment doesn't exist.", "supplierPaymentId");
            }
            if (store.paymentLinked(tenantId, in.supplierPaymentId())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_PAYMENT_LINKED", "A cheque is already written for this payment.").setProperty("field", "supplierPaymentId");
            }
        }
        Leaf leaf = store.leafToIssue(tenantId, bookId, in.leafNo()).orElseThrow(() -> new MarunthagamException(in.leafNo() == null ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_ENTITY,
                in.leafNo() == null ? "CHEQUE_BOOK_FULL" : "CHEQUE_LEAF_UNAVAILABLE", in.leafNo() == null ? "Every leaf of this book is used. Add a new cheque book." : "That leaf is not available: it is used, void or not in this book.")
                .setProperty("field", "leafNo"));
        store.issue(tenantId, leaf.id(), payee, amount, in.chequeDate(), in.supplierPaymentId(), memo, key, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE, leaf.id(), "Issued cheque " + pad(leaf.leafNo(), book.digits()) + " to " + payee + " for " + money(amount))
                .after(Map.of("leaf", leaf.leafNo(), "payee", payee, "amount", money(amount), "date", in.chequeDate().toString())));
        return new Issued(leafView(store.leaf(tenantId, leaf.id(), false).orElseThrow(), book.digits(), book.bankName(), book.last4()), false);
    }

    @Transactional
    public LeafView clear(UUID id, String ifMatch) {
        return move(id, ifMatch, "CLEARED", null, "ISSUED", "Only an issued cheque can be marked cleared.", "Marked cheque %s cleared");
    }

    @Transactional
    public LeafView cancel(UUID id, String reason, String ifMatch) {
        return move(id, ifMatch, "CANCELLED", reason(reason), "ISSUED", "Only an issued cheque can be cancelled.", "Cancelled cheque %s");
    }

    @Transactional
    public LeafView voidLeaf(UUID id, String reason, String ifMatch) {
        return move(id, ifMatch, "VOID", reason(reason), "UNUSED", "Only an unused leaf can be voided.", "Voided leaf %s");
    }

    private LeafView move(UUID id, String ifMatch, String to, String reason, String from, String wrong, String summary) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Leaf leaf = store.leaf(tenantId, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "CHEQUE_LEAF_NOT_FOUND", "This cheque leaf doesn't exist."));
        checkVersion(leaf.version(), ifMatch);
        if (!from.equals(leaf.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_LEAF_STATE", wrong + " This one is " + leaf.status().toLowerCase(Locale.ROOT) + ".");
        }
        Book book = store.book(tenantId, leaf.bookId(), false).orElseThrow(ChequeService::bookNotFound);
        store.setStatus(tenantId, id, to, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CHEQUE, id, summary.formatted(pad(leaf.leafNo(), book.digits()))).before(Map.of("status", from)).after(reason == null ? Map.of("status", to) : Map.of("status", to, "reason", reason)));
        return leafView(store.leaf(tenantId, id, false).orElseThrow(), book.digits(), book.bankName(), book.last4());
    }

    /** What the print needs: the leaf, the layout of its book and the account holder's name for the cheque. */
    @Transactional(readOnly = true)
    public PrintView print(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Leaf leaf = store.leaf(tenantId, id, false).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "CHEQUE_LEAF_NOT_FOUND", "This cheque leaf doesn't exist."));
        if (!"ISSUED".equals(leaf.status()) && !"CLEARED".equals(leaf.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CHEQUE_LEAF_STATE", "Only an issued cheque can be printed.");
        }
        Book book = store.book(tenantId, leaf.bookId(), false).orElseThrow(ChequeService::bookNotFound);
        Format format = store.format(tenantId, book.formatId(), false).orElseThrow();
        String holder = banks.findByTenantIdAndId(tenantId, book.bankAccountId()).map(b -> b.getDetails().holderName()).orElse("");
        return new PrintView(leafView(leaf, book.digits(), book.bankName(), book.last4()), view(format), holder);
    }

    @Transactional(readOnly = true)
    public Register register(String status, UUID bookId, String q, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !List.of("ISSUED", "CLEARED", "CANCELLED", "VOID").contains(st)) {
            throw bad("CHEQUE_STATUS_INVALID", "Status must be ISSUED, CLEARED, CANCELLED, VOID or ALL.", "status");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw bad("CHEQUE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.", "q");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw bad("CHEQUE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.", "from");
        }
        // A cheque number is printed with leading zeros but stored as a number: 000105 finds leaf 105.
        if (search.matches("\\d+") && search.replaceFirst("^0+", "").length() > 0) {
            search = search.replaceFirst("^0+", "");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        long total = store.registerCount(tenantId, st, bookId, like, from, to);
        long offset = (long) page * sz;
        List<LeafView> rows = offset >= total ? List.of() : store.register(tenantId, st, bookId, like, from, to, (int) offset, sz).stream().map(e -> leafView(e.leaf(), e.digits(), e.bankName(), e.last4())).toList();
        Object[] s = store.registerSummary(tenantId);
        return new Register(rows, (Long) s[0], (Long) s[1], (Long) s[2], money((BigDecimal) s[3]), page, sz, total, (int) ((total + sz - 1) / sz));
    }

    // ------------------------------------------------------------------ helpers

    private BookDetail detail(UUID tenantId, UUID id) {
        Book b = store.book(tenantId, id, false).orElseThrow(ChequeService::bookNotFound);
        List<Leaf> leaves = store.leaves(tenantId, id);
        Format f = store.format(tenantId, b.formatId(), false).orElseThrow();
        return new BookDetail(bookView(b, store.counts(tenantId).getOrDefault(id, new long[5]), leaves), view(f), leaves.stream().map(l -> leafView(l, b.digits(), b.bankName(), b.last4())).toList());
    }

    private static BookView bookView(Book b, long[] c, List<Leaf> leaves) {
        Leaf next = leaves.stream().filter(l -> "UNUSED".equals(l.status())).findFirst().orElse(null);
        return new BookView(b.id(), b.bankAccountId(), b.bankName(), b.last4(), b.formatId(), b.formatName(), pad(b.fromNo(), b.digits()), pad(b.toNo(), b.digits()), b.toNo() - b.fromNo() + 1, c[0], c[1], c[2], c[3], c[4],
                next == null ? null : pad(next.leafNo(), b.digits()), b.status(), b.version());
    }

    private static LeafView leafView(Leaf l, int digits, String bank, String last4) {
        return new LeafView(l.id(), l.bookId(), pad(l.leafNo(), digits), l.status(), l.payee(), l.amount() == null ? null : money(l.amount()), l.chequeDate(), l.supplierPaymentId(), l.memo(), l.reason(), l.issuedAt(), l.clearedAt(), bank,
                last4, l.version());
    }

    private static FormatView view(Format f) {
        return new FormatView(f.id(), f.name(), f.widthMm().toPlainString(), f.heightMm().toPlainString(), f.dateX().toPlainString(), f.dateY().toPlainString(), f.payeeX().toPlainString(), f.payeeY().toPlainString(),
                f.wordsX().toPlainString(), f.wordsY().toPlainString(), f.amountX().toPlainString(), f.amountY().toPlainString(), f.crossingX().toPlainString(), f.crossingY().toPlainString(), f.dateFormat(), f.active(), f.version());
    }

    private BigDecimal amount(String text) {
        try {
            BigDecimal a = new BigDecimal(text == null ? "" : text.trim());
            if (a.signum() > 0 && a.scale() <= 2 && a.compareTo(new BigDecimal(properties.maxAmount())) <= 0) {
                return a.setScale(2, RoundingMode.UNNECESSARY);
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw bad("CHEQUE_AMOUNT_INVALID", "Enter an amount above 0 with up to 2 decimals, not above " + properties.maxAmount() + ".", "amount");
    }

    private static String reason(String text) {
        String t = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (t.isEmpty() || t.length() > 200 || CONTROL.matcher(t).find()) {
            throw bad("CHEQUE_REASON_INVALID", "Say why, in up to 200 characters.", "reason");
        }
        return t;
    }

    private static void checkVersion(long version, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static String pad(int no, int digits) {
        return String.format("%0" + digits + "d", no);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bookNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CHEQUE_BOOK_NOT_FOUND", "This cheque book doesn't exist.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
