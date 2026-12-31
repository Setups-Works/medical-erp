package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccount;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeBook;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeFormat;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLayout;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf.Status;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf.Written;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.dto.request.ChequeBookRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.ChequeFormatRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.ChequeIssueRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBookDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBookResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeFormatResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeLeafResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequePrintResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeRegisterResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.payment.mapper.ChequeMapper;
import com.setupsworks.marunthagam.modules.payment.repository.BankAccountRepository;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeBookRepository;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeFormatRepository;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeLeafRepository;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeLeafRepository.BookCount;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeLeafRepository.StatusSum;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeRegisterFilter;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentRepository;
import com.setupsworks.marunthagam.modules.payment.repository.SystemChequeFormatRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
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

    /** {@code replayed}: an earlier issue with the same Idempotency-Key was returned. */
    public record Issued(ChequeLeafResponse leaf, boolean replayed) {
    }

    private static final String MANAGE = "payment.cheque.manage";
    private static final List<String> DATE_FORMATS = List.of("DDMMYYYY", "DD-MM-YYYY", "DD/MM/YYYY");
    private static final int FORMAT_NAME_MAX = 80;
    private static final int PAYEE_MAX = 100;
    private static final int NOTE_MAX = 200;
    private static final int LAST_NUMBER = 999_999_999;
    private static final Pattern MM = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");

    private final ChequeFormatRepository formats;
    private final SystemChequeFormatRepository startingFormats;
    private final ChequeBookRepository books;
    private final ChequeLeafRepository leaves;
    private final BankAccountRepository banks;
    private final SupplierPaymentRepository payments;
    private final ChequeMapper mapper;
    private final SettlementForm form;
    private final ChequeProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ChequeService(ChequeFormatRepository formats, SystemChequeFormatRepository startingFormats,
            ChequeBookRepository books, ChequeLeafRepository leaves, BankAccountRepository banks,
            SupplierPaymentRepository payments, ChequeMapper mapper, SettlementForm form, ChequeProperties properties,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.formats = formats;
        this.startingFormats = startingFormats;
        this.books = books;
        this.leaves = leaves;
        this.banks = banks;
        this.payments = payments;
        this.mapper = mapper;
        this.form = form;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ options and formats

    public ChequeOptionsResponse options() {
        return new ChequeOptionsResponse(properties.maxLeaves(), properties.maxPostDatedDays(), properties.maxAmount(),
                DATE_FORMATS, PAYEE_MAX, NOTE_MAX);
    }

    /** Someone who may manage cheques gets the platform's starting layouts as the business's own on the first call. */
    @Transactional
    public List<ChequeFormatResponse> formats() {
        UUID tenantId = TenantContext.requireTenantId();
        if (permissions.has(MANAGE) && !formats.existsByTenantId(tenantId)) {
            formats.lock("cheque_format:start:" + tenantId);
            if (!formats.existsByTenantId(tenantId)) {
                Instant now = clock.instant();
                formats.saveAllAndFlush(startingFormats.findAllByOrderBySortOrder().stream()
                        .map(s -> new ChequeFormat(tenantId, s.getName(), s.getLayout(), userId(), now)).toList());
            }
        }
        return formats.findAllByName(tenantId).stream().map(mapper::toResponse).toList();
    }

    @Transactional
    public ChequeFormatResponse addFormat(ChequeFormatRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = formatName(in);
        ChequeLayout layout = layout(in);
        if (formats.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw formatNameTaken();
        }
        ChequeFormat format = formats.saveAndFlush(new ChequeFormat(tenantId, name, layout, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE, format.getId(),
                "Added cheque format " + name).after(Map.of("name", name)));
        return mapper.toResponse(format);
    }

    @Transactional
    public ChequeFormatResponse updateFormat(UUID id, ChequeFormatRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        ChequeFormat format = formats.findForUpdate(tenantId, id).orElseThrow(() ->
                PaymentErrors.notFound("CHEQUE_FORMAT_NOT_FOUND", "This format doesn't exist."));
        requireVersion(format.getVersion(), version);
        String name = formatName(in);
        ChequeLayout layout = layout(in);
        boolean active = in.active() == null ? format.isActive() : in.active();
        if (formats.existsByTenantIdAndNameIgnoreCaseAndIdNot(tenantId, name, id)) {
            throw formatNameTaken();
        }
        String before = format.getName();
        format.change(name, layout, active, userId(), clock.instant());
        formats.saveAndFlush(format);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CHEQUE, id, "Changed cheque format " + name)
                .before(Map.of("name", before)).after(Map.of("name", name, "active", active)));
        return mapper.toResponse(format);
    }

    private static String formatName(ChequeFormatRequest in) {
        return text(in.name(), FORMAT_NAME_MAX).orElseThrow(() -> invalid("CHEQUE_FORMAT_NAME_INVALID",
                "Enter a name of up to " + FORMAT_NAME_MAX + " characters.", "name"));
    }

    private static ChequeLayout layout(ChequeFormatRequest in) {
        BigDecimal w = mm(in.widthMm(), "widthMm", BigDecimal.valueOf(50), BigDecimal.valueOf(400));
        BigDecimal h = mm(in.heightMm(), "heightMm", BigDecimal.valueOf(30), BigDecimal.valueOf(200));
        BigDecimal dateX = within(in.dateX(), "dateX", w);
        BigDecimal dateY = within(in.dateY(), "dateY", h);
        BigDecimal payeeX = within(in.payeeX(), "payeeX", w);
        BigDecimal payeeY = within(in.payeeY(), "payeeY", h);
        BigDecimal wordsX = within(in.wordsX(), "wordsX", w);
        BigDecimal wordsY = within(in.wordsY(), "wordsY", h);
        BigDecimal amountX = within(in.amountX(), "amountX", w);
        BigDecimal amountY = within(in.amountY(), "amountY", h);
        BigDecimal crossingX = within(in.crossingX(), "crossingX", w);
        BigDecimal crossingY = within(in.crossingY(), "crossingY", h);
        String dateFormat = in.dateFormat() == null ? "" : in.dateFormat().trim();
        if (!DATE_FORMATS.contains(dateFormat)) {
            throw invalid("CHEQUE_FORMAT_DATE_INVALID", "Choose how the date is printed.", "dateFormat");
        }
        return new ChequeLayout(w, h, dateX, dateY, payeeX, payeeY, wordsX, wordsY, amountX, amountY, crossingX,
                crossingY, dateFormat);
    }

    /** A position on the leaf: 0 up to its width or height. */
    private static BigDecimal within(String typed, String field, BigDecimal max) {
        return mm(typed, field, BigDecimal.ZERO, max);
    }

    private static BigDecimal mm(String typed, String field, BigDecimal min, BigDecimal max) {
        String t = typed == null ? "" : typed.trim();
        if (!MM.matcher(t).matches() || new BigDecimal(t).compareTo(min) < 0 || new BigDecimal(t).compareTo(max) > 0) {
            throw invalid("CHEQUE_FORMAT_SIZE_INVALID", "Enter a measure in mm between "
                    + min.stripTrailingZeros().toPlainString() + " and " + max.stripTrailingZeros().toPlainString()
                    + ", up to 2 decimals.", field);
        }
        return new BigDecimal(t).setScale(2, RoundingMode.UNNECESSARY);
    }

    // ------------------------------------------------------------------ books

    @Transactional(readOnly = true)
    public List<ChequeBookResponse> books(String status) {
        UUID tenantId = TenantContext.requireTenantId();
        ChequeBook.Status only = choice(List.of(ChequeBook.Status.values()), status,
                "CHEQUE_BOOK_STATUS_INVALID", "Status must be ACTIVE, CLOSED or ALL.");
        List<ChequeBook> found = only == null ? books.findByTenantIdOrderByCreatedAtDescFromNoAsc(tenantId)
                : books.findByTenantIdAndStatusOrderByCreatedAtDescFromNoAsc(tenantId, only);
        Map<UUID, List<BookCount>> counts = found.isEmpty() ? Map.of()
                : leaves.countByBook(tenantId, found.stream().map(ChequeBook::getId).toList()).stream()
                        .collect(Collectors.groupingBy(BookCount::getBookId));
        return found.stream().map(b -> mapper.toResponse(b, counted(b, counts.getOrDefault(b.getId(), List.of()))))
                .toList();
    }

    @Transactional
    public ChequeBookDetailResponse addBook(ChequeBookRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        if (in.bankAccountId() == null) {
            throw invalid("CHEQUE_BOOK_BANK_REQUIRED", "Choose the bank account.", "bankAccountId");
        }
        BankAccount bank = banks.findByTenantIdAndId(tenantId, in.bankAccountId()).orElseThrow(() ->
                invalid("CHEQUE_BOOK_BANK_INVALID", "This bank account doesn't exist.", "bankAccountId"));
        if (!bank.isActive()) {
            throw invalid("CHEQUE_BOOK_BANK_INVALID", "This bank account is switched off.", "bankAccountId");
        }
        ChequeFormat format = Optional.ofNullable(in.formatId())
                .flatMap(id -> formats.findByTenantIdAndId(tenantId, id)).filter(ChequeFormat::isActive)
                .orElseThrow(() -> invalid("CHEQUE_BOOK_FORMAT_INVALID", "Choose an active cheque format.", "formatId"));
        Integer from = in.fromNo();
        Integer to = in.toNo();
        if (from == null || to == null || from < 1 || to > LAST_NUMBER) {
            throw invalid("CHEQUE_BOOK_RANGE_INVALID",
                    "Enter the first and last cheque numbers, from 1 to " + LAST_NUMBER + ".", "fromNo");
        }
        if (to < from || to - from + 1 > properties.maxLeaves()) {
            throw invalid("CHEQUE_BOOK_RANGE_INVALID", "A book has 1 to " + properties.maxLeaves()
                    + " leaves: the last number can't be below the first.", "toNo");
        }
        if (books.overlaps(tenantId, bank.getId(), from, to)) {
            throw PaymentErrors.conflict("CHEQUE_BOOK_RANGE_TAKEN",
                    "Some of these numbers are already in another cheque book of this account.")
                    .setProperty("field", "fromNo");
        }
        UUID by = userId();
        Instant now = clock.instant();
        ChequeBook book = books.saveAndFlush(new ChequeBook(bank, format, from, to, by, now));
        List<ChequeLeaf> all = leaves.saveAllAndFlush(
                IntStream.rangeClosed(from, to).mapToObj(no -> new ChequeLeaf(book, no, by, now)).toList());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE, book.getId(), "Added cheque book "
                + book.getFirstNumber() + " to " + book.getLastNumber() + " for the account ending "
                + bank.getDetails().last4()).after(Map.of("from", from, "to", to)));
        return detail(book, all);
    }

    @Transactional(readOnly = true)
    public ChequeBookDetailResponse book(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        ChequeBook book = books.findByTenantIdAndId(tenantId, id).orElseThrow(ChequeService::bookNotFound);
        return detail(book, leaves.findByTenantIdAndBookIdOrderByLeafNo(tenantId, id));
    }

    @Transactional
    public ChequeBookDetailResponse closeBook(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        ChequeBook book = books.findForUpdate(tenantId, id).orElseThrow(ChequeService::bookNotFound);
        requireVersion(book.getVersion(), version);
        if (book.isClosed()) {
            throw PaymentErrors.conflict("CHEQUE_BOOK_CLOSED", "This book is already closed.");
        }
        book.close(userId(), clock.instant());
        books.saveAndFlush(book);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CHEQUE, id,
                "Closed cheque book " + book.getFirstNumber() + " to " + book.getLastNumber())
                .before(Map.of("status", "ACTIVE")).after(Map.of("status", "CLOSED")));
        return detail(book, leaves.findByTenantIdAndBookIdOrderByLeafNo(tenantId, id));
    }

    // ------------------------------------------------------------------ leaves

    /** Writes a cheque on the lowest unused leaf of the book (or the named one): payee, amount, date, and optionally the supplier payment it settles. */
    @Transactional
    public Issued issue(UUID bookId, ChequeIssueRequest in, UUID key) {
        UUID tenantId = TenantContext.requireTenantId();
        // One writer per book from here: a retry waits, then finds what the first one wrote.
        ChequeBook book = books.findForUpdate(tenantId, bookId).orElseThrow(ChequeService::bookNotFound);
        Optional<ChequeLeaf> earlier = key == null ? Optional.empty()
                : leaves.findByTenantIdAndIdempotencyKey(tenantId, key);
        if (earlier.isPresent()) {
            if (!earlier.get().getBook().getId().equals(bookId)) {
                throw PaymentErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                        "This Idempotency-Key was used for another cheque book.");
            }
            return new Issued(mapper.toResponse(earlier.get()), true);
        }
        if (book.isClosed()) {
            throw PaymentErrors.conflict("CHEQUE_BOOK_CLOSED", "This book is closed. Add a new cheque book.");
        }
        Written written = written(tenantId, in);
        ChequeLeaf leaf = in.leafNo() == null
                ? leaves.findFirstByTenantIdAndBookIdAndStatusOrderByLeafNo(tenantId, bookId, Status.UNUSED)
                        .orElseThrow(() -> PaymentErrors.conflict("CHEQUE_BOOK_FULL",
                                "Every leaf of this book is used. Add a new cheque book.").setProperty("field", "leafNo"))
                : leaves.findByTenantIdAndBookIdAndLeafNoAndStatus(tenantId, bookId, in.leafNo(), Status.UNUSED)
                        .orElseThrow(() -> PaymentErrors.refused("CHEQUE_LEAF_UNAVAILABLE",
                                "That leaf is not available: it is used, void or not in this book.")
                                .setProperty("field", "leafNo"));
        leaf.issue(written, key, userId(), clock.instant());
        leaves.saveAndFlush(leaf);
        String amount = AmountText.two(written.amount());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE, leaf.getId(),
                "Issued cheque " + leaf.getNumber() + " to " + written.payee() + " for " + amount)
                .after(Map.of("leaf", leaf.getLeafNo(), "payee", written.payee(), "amount", amount, "date",
                        written.chequeDate().toString())));
        return new Issued(mapper.toResponse(leaf), false);
    }

    private Written written(UUID tenantId, ChequeIssueRequest in) {
        String payee = text(in.payee(), PAYEE_MAX).orElseThrow(() -> invalid("CHEQUE_PAYEE_INVALID",
                "Enter the payee's name, up to " + PAYEE_MAX + " characters.", "payee"));
        BigDecimal amount = amount(in.amount());
        LocalDate today = form.today();
        int ahead = properties.maxPostDatedDays();
        if (in.chequeDate() == null || in.chequeDate().isBefore(today) || in.chequeDate().isAfter(today.plusDays(ahead))) {
            throw invalid("CHEQUE_DATE_INVALID", "The cheque date is today or up to " + ahead + " days ahead.",
                    "chequeDate");
        }
        String memo = in.memo() == null || in.memo().isBlank() ? null : text(in.memo(), NOTE_MAX).orElseThrow(() ->
                invalid("CHEQUE_MEMO_INVALID", "Keep the note to " + NOTE_MAX + " characters, on one line.", "memo"));
        UUID paymentId = in.supplierPaymentId();
        if (paymentId != null) {
            if (!payments.existsByTenantIdAndId(tenantId, paymentId)) {
                throw invalid("CHEQUE_PAYMENT_INVALID", "This supplier payment doesn't exist.", "supplierPaymentId");
            }
            if (leaves.existsByTenantIdAndSupplierPaymentIdAndStatusIn(tenantId, paymentId,
                    List.of(Status.ISSUED, Status.CLEARED))) {
                throw PaymentErrors.conflict("CHEQUE_PAYMENT_LINKED", "A cheque is already written for this payment.")
                        .setProperty("field", "supplierPaymentId");
            }
        }
        return new Written(payee, amount, in.chequeDate(), paymentId, memo);
    }

    private BigDecimal amount(String typed) {
        try {
            BigDecimal a = new BigDecimal(typed == null ? "" : typed.trim());
            if (a.signum() > 0 && a.scale() <= 2 && a.compareTo(new BigDecimal(properties.maxAmount())) <= 0) {
                return a.setScale(2, RoundingMode.UNNECESSARY);
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw invalid("CHEQUE_AMOUNT_INVALID",
                "Enter an amount above 0 with up to 2 decimals, not above " + properties.maxAmount() + ".", "amount");
    }

    @Transactional
    public ChequeLeafResponse clear(UUID id, long version) {
        return move(id, version, Status.ISSUED, null, leaf -> leaf.clear(userId(), clock.instant()),
                "Only an issued cheque can be marked cleared.", "Marked cheque %s cleared");
    }

    @Transactional
    public ChequeLeafResponse cancel(UUID id, String typedReason, long version) {
        String reason = reason(typedReason);
        return move(id, version, Status.ISSUED, reason, leaf -> leaf.cancel(reason, userId(), clock.instant()),
                "Only an issued cheque can be cancelled.", "Cancelled cheque %s");
    }

    @Transactional
    public ChequeLeafResponse voidLeaf(UUID id, String typedReason, long version) {
        String reason = reason(typedReason);
        return move(id, version, Status.UNUSED, reason, leaf -> leaf.spoil(reason, userId(), clock.instant()),
                "Only an unused leaf can be voided.", "Voided leaf %s");
    }

    private ChequeLeafResponse move(UUID id, long version, Status from, String reason, Consumer<ChequeLeaf> change,
            String refusal, String summary) {
        ChequeLeaf leaf = leaves.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(ChequeService::leafNotFound);
        requireVersion(leaf.getVersion(), version);
        if (leaf.getStatus() != from) {
            throw PaymentErrors.conflict("CHEQUE_LEAF_STATE",
                    refusal + " This one is " + leaf.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        change.accept(leaf);
        leaves.saveAndFlush(leaf);
        String to = leaf.getStatus().name();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CHEQUE, id, summary.formatted(leaf.getNumber()))
                .before(Map.of("status", from.name()))
                .after(reason == null ? Map.of("status", to) : Map.of("status", to, "reason", reason)));
        return mapper.toResponse(leaf);
    }

    /** What the print needs: the leaf, the layout of its book and the account holder's name for the cheque. */
    @Transactional(readOnly = true)
    public ChequePrintResponse print(UUID id) {
        ChequeLeaf leaf = leaves.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(ChequeService::leafNotFound);
        if (leaf.getStatus() != Status.ISSUED && leaf.getStatus() != Status.CLEARED) {
            throw PaymentErrors.conflict("CHEQUE_LEAF_STATE", "Only an issued cheque can be printed.");
        }
        return new ChequePrintResponse(mapper.toResponse(leaf), mapper.toResponse(leaf.getBook().getFormat()),
                leaf.getBook().getBankAccount().getDetails().holderName());
    }

    @Transactional(readOnly = true)
    public ChequeRegisterResponse register(String status, UUID bookId, String q, LocalDate from, LocalDate to, int page,
            int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Status only = choice(List.of(Status.ISSUED, Status.CLEARED, Status.CANCELLED, Status.VOID), status,
                "CHEQUE_STATUS_INVALID", "Status must be ISSUED, CLEARED, CANCELLED, VOID or ALL.");
        String search = q == null ? "" : SearchText.tidy(q);
        if (search.length() == 1) {
            throw invalid("CHEQUE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.", "q");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw invalid("CHEQUE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.", "from");
        }
        // A cheque number is printed with leading zeros but stored as a number: 000105 finds leaf 105.
        if (search.matches("0+\\d*[1-9]\\d*")) {
            search = search.replaceFirst("^0+", "");
        }
        Page<ChequeLeaf> found = leaves.findAll(new ChequeRegisterFilter(tenantId, only, bookId,
                search.isEmpty() ? null : search, from, to).toSpecification(),
                Paging.at(page, size).withSort(ChequeRegisterFilter.NEWEST));
        Map<Status, StatusSum> sums = new EnumMap<>(Status.class);
        leaves.sumByStatus(tenantId).forEach(s -> sums.put(s.getStatus(), s));
        BigDecimal outstanding = sums.containsKey(Status.ISSUED) ? sums.get(Status.ISSUED).getAmount() : null;
        return new ChequeRegisterResponse(found.map(mapper::toResponse).getContent(), count(sums, Status.ISSUED),
                count(sums, Status.CLEARED), count(sums, Status.CANCELLED), AmountText.two(Decimals.orZero(outstanding)),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    // ------------------------------------------------------------------ helpers

    private static long count(Map<Status, StatusSum> sums, Status status) {
        return sums.containsKey(status) ? sums.get(status).getLeaves() : 0;
    }

    private ChequeBookDetailResponse detail(ChequeBook book, List<ChequeLeaf> all) {
        List<BookCount> counts = leaves.countByBook(book.getTenantId(), List.of(book.getId()));
        return new ChequeBookDetailResponse(mapper.toResponse(book, counted(book, counts)),
                mapper.toResponse(book.getFormat()), all.stream().map(mapper::toResponse).toList());
    }

    private static ChequeMapper.Leaves counted(ChequeBook book, Collection<BookCount> counts) {
        Map<Status, BookCount> by = new EnumMap<>(Status.class);
        counts.forEach(c -> by.put(c.getStatus(), c));
        long[] n = Arrays.stream(Status.values()).mapToLong(s -> by.containsKey(s) ? by.get(s).getLeaves() : 0).toArray();
        BookCount unused = by.get(Status.UNUSED);
        return new ChequeMapper.Leaves(n[Status.UNUSED.ordinal()], n[Status.ISSUED.ordinal()],
                n[Status.CLEARED.ordinal()], n[Status.CANCELLED.ordinal()], n[Status.VOID.ordinal()],
                unused == null ? null : book.printed(unused.getFirstNo()));
    }

    /** Null = every status: nothing or ALL was asked for. */
    private static <E extends Enum<E>> E choice(List<E> allowed, String typed, String code, String message) {
        String t = typed == null ? "" : typed.trim().toUpperCase(Locale.ROOT);
        if (t.isEmpty() || t.equals("ALL")) {
            return null;
        }
        return allowed.stream().filter(e -> e.name().equals(t)).findFirst()
                .orElseThrow(() -> invalid(code, message, "status"));
    }

    private static String reason(String typed) {
        return text(typed, NOTE_MAX).orElseThrow(() -> invalid("CHEQUE_REASON_INVALID",
                "Say why, in up to " + NOTE_MAX + " characters.", "reason"));
    }

    /** Tidy text; empty when there is none, it is too long or it has control characters. */
    private static Optional<String> text(String typed, int max) {
        return Optional.ofNullable(PaymentRules.tidy(typed)).filter(t -> t.length() <= max && !PaymentRules.hasControl(t));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static void requireVersion(long actual, long expected) {
        if (actual != expected) {
            throw PaymentErrors.stale();
        }
    }

    private static MarunthagamException formatNameTaken() {
        return PaymentErrors.conflict("CHEQUE_FORMAT_NAME_TAKEN", "There is already a format with this name.")
                .setProperty("field", "name");
    }

    private static MarunthagamException bookNotFound() {
        return PaymentErrors.notFound("CHEQUE_BOOK_NOT_FOUND", "This cheque book doesn't exist.");
    }

    private static MarunthagamException leafNotFound() {
        return PaymentErrors.notFound("CHEQUE_LEAF_NOT_FOUND", "This cheque leaf doesn't exist.");
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return PaymentErrors.invalid(code, message).setProperty("field", field);
    }
}
