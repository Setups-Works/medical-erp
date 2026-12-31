package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeDetails;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;
import com.setupsworks.marunthagam.modules.payment.dto.request.SettlementStatusFilter;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup.ModeRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;

import org.springframework.stereotype.Component;

/**
 * The rules a payment to a supplier and a receipt from a customer share: exact money, tidy text, cheque details all or
 * none (required exactly for the modes in {@code meno.payment.cheque-mode-codes}), how far ahead a date may be, and no
 * more allocated than the amount. The refusals differ only in their code prefix and words ({@link Kind}).
 */
@Component
class SettlementForm {

    static final int REFERENCE_MAX = 200;
    static final int CHEQUE_NO_MAX = 40;
    static final int CHEQUE_BANK_MAX = 100;
    static final int REASON_MAX = 200;
    private static final int MIN_SEARCH = 2;
    private static final String MONEY_MESSAGE = "Enter an amount above 0, with up to 4 decimals.";
    /** Business day = India (no per-tenant time zone setting yet), as the other "today" rules. */
    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    enum Kind {
        PAYMENT("bill"), RECEIPT("invoice");

        private final String bill;

        Kind(String bill) {
            this.bill = bill;
        }

        /** The word for the document, also the start of its date field. */
        String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        String dateField() {
            return word() + "Date";
        }

        String code(String reason) {
            return name() + "_" + reason;
        }
    }

    record TypedAllocation(UUID invoiceId, String amount) {
    }

    /** As it came in. */
    record Typed(UUID partyId, UUID branchId, LocalDate docDate, String amount, String modeCode, String reference,
            String chequeNo, LocalDate chequeDate, String chequeBank, List<TypedAllocation> allocations) {
    }

    record Allocation(UUID invoiceId, BigDecimal amount) {
    }

    /** After the checks that need no data: no bill twice, allocations within the amount. */
    record Checked(UUID partyId, UUID branchId, LocalDate docDate, BigDecimal amount, String modeCode,
            String reference, String chequeNo, LocalDate chequeDate, String chequeBank, List<Allocation> allocations) {

        /** The same request gives the same text, whatever the order of its bills. */
        String hash() {
            List<String> parts = new ArrayList<>(List.of(partyId.toString(), branchId.toString(), docDate.toString(),
                    amount.toPlainString(), modeCode, String.valueOf(reference), String.valueOf(chequeNo),
                    String.valueOf(chequeDate), String.valueOf(chequeBank)));
            allocations.stream().sorted(Comparator.comparing(Allocation::invoiceId))
                    .forEach(a -> parts.add(a.invoiceId() + ":" + a.amount().toPlainString()));
            return PaymentRules.requestHash(parts);
        }

        ChequeDetails cheque() {
            return chequeNo == null ? null : new ChequeDetails(chequeNo, chequeDate, chequeBank);
        }
    }

    private final SupplierPaymentProperties properties;
    private final PaymentModeLookup modes;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final Clock clock;

    SettlementForm(SupplierPaymentProperties properties, PaymentModeLookup modes, BranchDirectory branches,
            FinancialYearLookup years, Clock clock) {
        this.properties = properties;
        this.modes = modes;
        this.branches = branches;
        this.years = years;
        this.clock = clock;
    }

    /** Null = every status. */
    static SettlementStatus status(SettlementStatusFilter asked) {
        return asked == null ? null : SettlementStatus.valueOf(asked.name());
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    Checked check(Kind kind, Typed in) {
        List<Map<String, String>> errors = new ArrayList<>();
        BigDecimal amount = PaymentRules.positiveMoney(in.amount()).orElse(null);
        if (amount == null) {
            errors.add(fieldError("amount", "PATTERN", MONEY_MESSAGE));
        }
        String reference = text(errors, "reference", in.reference(), REFERENCE_MAX, "the reference");
        String chequeNo = text(errors, "chequeNo", in.chequeNo(), CHEQUE_NO_MAX, "the cheque number");
        String chequeBank = text(errors, "chequeBank", in.chequeBank(), CHEQUE_BANK_MAX, "the bank name");
        List<Allocation> allocations = allocations(kind, in.allocations(), amount, errors);
        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        return new Checked(in.partyId(), in.branchId(), in.docDate(), amount, in.modeCode(), reference, chequeNo,
                in.chequeDate(), chequeBank, allocations);
    }

    private static String text(List<Map<String, String>> errors, String field, String typed, int max, String what) {
        String t = PaymentRules.tidy(typed);
        if (t != null && (t.length() > max || PaymentRules.hasControl(t))) {
            errors.add(fieldError(field, "SIZE", "Keep " + what + " under " + max + " characters."));
        }
        return t;
    }

    private List<Allocation> allocations(Kind kind, List<TypedAllocation> given, BigDecimal amount,
            List<Map<String, String>> errors) {
        if (given.size() > properties.maxAllocations()) {
            errors.add(fieldError("allocations", "SIZE", "Allocate to at most " + properties.maxAllocations() + " "
                    + kind.bill + "s in one payment."));
            return List.of();
        }
        List<Allocation> allocations = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < given.size(); i++) {
            TypedAllocation a = given.get(i);
            Optional<BigDecimal> part = PaymentRules.positiveMoney(a.amount());
            if (a.invoiceId() == null) {
                errors.add(fieldError("allocations[" + i + "].invoiceId", "NOT_NULL", "Choose the " + kind.bill + "."));
            } else if (part.isEmpty()) {
                errors.add(fieldError("allocations[" + i + "].amount", "PATTERN", MONEY_MESSAGE));
            } else if (!seen.add(a.invoiceId())) {
                throw PaymentErrors.refused(kind.code("DUPLICATE_INVOICE"),
                        "Each " + kind.bill + " can appear on one line only.");
            } else {
                allocations.add(new Allocation(a.invoiceId(), part.get()));
                total = total.add(part.get());
            }
        }
        if (errors.isEmpty() && total.compareTo(amount) > 0) {
            throw PaymentErrors.refused(kind.code("OVER_ALLOCATED"),
                    "The " + kind.bill + "s add up to " + AmountText.four(total) + ", more than the " + kind.word()
                            + " of " + AmountText.four(amount) + ".")
                    .setProperty("allocated", AmountText.four(total)).setProperty("amount", AmountText.four(amount));
        }
        return allocations;
    }

    BranchSummary branch(Kind kind, UUID tenantId, UUID branchId) {
        return branches.branches(tenantId).stream().filter(b -> b.id().equals(branchId)).findFirst()
                .orElseThrow(() -> branchNotFound(kind));
    }

    static MarunthagamException branchNotFound(Kind kind) {
        return PaymentErrors.notFound(kind.code("BRANCH_NOT_FOUND"), "This branch doesn't exist.");
    }

    void requireDateAllowed(Kind kind, LocalDate date) {
        int ahead = properties.maxFutureDays();
        if (date.isAfter(today().plusDays(ahead))) {
            throw PaymentErrors.refused(kind.code("DATE_INVALID"), ahead == 0
                    ? "The " + kind.word() + " date can't be in the future."
                    : "The " + kind.word() + " date can be at most " + ahead + " days ahead.")
                    .setProperty("field", kind.dateField());
        }
    }

    /** The chosen mode, with cheque details exactly where that mode wants them. */
    ModeRef mode(Kind kind, UUID tenantId, Checked in) {
        ModeRef mode = modes.activeMode(tenantId, in.modeCode()).orElseThrow(() -> PaymentErrors.refused(
                kind.code("MODE_UNKNOWN"), "Choose a " + kind.word() + " mode from the list.")
                .setProperty("field", "modeCode"));
        boolean any = in.chequeNo() != null || in.chequeDate() != null || in.chequeBank() != null;
        boolean all = in.chequeNo() != null && in.chequeDate() != null && in.chequeBank() != null;
        boolean chequeMode = properties.chequeModeCodes().contains(mode.code());
        if (any && !all) {
            throw cheque(kind, "Enter the cheque number, date and bank together, or leave them all empty.");
        }
        if (chequeMode && !all) {
            throw cheque(kind, "Enter the cheque number, date and bank for " + mode.name() + ".");
        }
        if (any && !properties.chequeModeCodes().isEmpty() && !chequeMode) {
            throw cheque(kind, "Cheque details belong to a cheque payment, not " + mode.name() + ".");
        }
        if (all && in.chequeDate().isAfter(in.docDate().plusDays(properties.maxPdcDays()))) {
            throw cheque(kind, "A cheque can be dated at most " + properties.maxPdcDays() + " days after the payment.");
        }
        return mode;
    }

    UUID financialYear(Kind kind, UUID branchId, LocalDate date) {
        return years.forBranchOn(branchId, date).orElseThrow(() -> PaymentErrors.refused(
                kind.code("NO_FINANCIAL_YEAR"), "There is no financial year for the " + kind.word()
                        + " date. Ask the owner to set up the books.")).id();
    }

    static String reason(String typed) {
        String reason = PaymentRules.tidy(typed);
        if (reason == null || reason.length() > REASON_MAX || PaymentRules.hasControl(reason)) {
            throw invalid(List.of(fieldError("reason", "SIZE",
                    "Write a reason of up to " + REASON_MAX + " characters.")));
        }
        return reason;
    }

    static String search(Kind kind, String q) {
        String search = PaymentRules.tidy(q);
        if (search != null && search.length() < MIN_SEARCH) {
            throw PaymentErrors.invalid(kind.code("SEARCH_TOO_SHORT"),
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    static void requireRange(Kind kind, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw PaymentErrors.invalid(kind.code("DATE_RANGE_INVALID"),
                    "The 'from' date must not be after the 'to' date.");
        }
    }

    static MarunthagamException wrongState(Kind kind, String message) {
        return PaymentErrors.conflict(kind.code("STATE_INVALID"), message);
    }

    private static MarunthagamException cheque(Kind kind, String message) {
        return PaymentErrors.refused(kind.code("CHEQUE_INVALID"), message).setProperty("field", "chequeNo");
    }

    static Map<String, String> fieldError(String field, String code, String message) {
        return Map.of("field", field, "code", code, "message", message);
    }

    /** The same Problem Details shape as Bean Validation failures: COMMON_VALIDATION_FAILED with errors[]. */
    static MarunthagamException invalid(List<Map<String, String>> errors) {
        return PaymentErrors.invalid("COMMON_VALIDATION_FAILED", "Some request values are not valid.")
                .setProperty("errors", errors);
    }
}
