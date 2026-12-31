package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;

/** Which ledgers each kind of manual voucher may debit and credit (ACX-01). */
final class JournalRules {

    static final List<String> KINDS = List.of("JOURNAL", "CONTRA", "RECEIPT", "PAYMENT");

    /** One line of the voucher; {@code money}: a cash or bank ledger. */
    record Line(Entry entry, boolean money) {

        boolean isDebit() {
            return "DR".equals(entry.side());
        }
    }

    private JournalRules() {
    }

    static String voucherType(String kind) {
        return switch (kind) {
            case "RECEIPT" -> "RECEIPT_VOUCHER";
            case "PAYMENT" -> "PAYMENT_VOUCHER";
            default -> kind;
        };
    }

    /** The number series of the kind. */
    static String docType(String kind) {
        return switch (kind) {
            case "JOURNAL" -> "JNL";
            case "CONTRA" -> "CTR";
            case "RECEIPT" -> "RVC";
            default -> "PVC";
        };
    }

    static BigDecimal total(List<Line> lines, boolean debit) {
        return lines.stream().filter(l -> l.isDebit() == debit).map(l -> l.entry().amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Both sides are there and equal, no ledger is on both, and the ledgers suit the kind. */
    static void check(String kind, List<Line> lines) {
        BigDecimal debit = total(lines, true);
        BigDecimal credit = total(lines, false);
        if (debit.compareTo(credit) != 0) {
            throw AccountingErrors.refused("ACCOUNTING_JOURNAL_UNBALANCED", "Debits " + AmountText.two(debit)
                    + " and credits " + AmountText.two(credit) + " must be equal.").setProperty("field", "lines");
        }
        Set<UUID> debited = ledgers(lines, true);
        Set<UUID> credited = ledgers(lines, false);
        if (debited.isEmpty() || credited.isEmpty()) {
            throw invalid("ACCOUNTING_JOURNAL_LINES_INVALID", "A voucher needs at least one debit and one credit.");
        }
        if (debited.stream().anyMatch(credited::contains)) {
            throw invalid("ACCOUNTING_JOURNAL_SAME_LEDGER", "A ledger can't be on both sides of one voucher.");
        }
        switch (kind) {
            case "JOURNAL" -> {
                if (lines.stream().anyMatch(Line::money)) {
                    throw invalid("ACCOUNTING_JOURNAL_MONEY_LEDGER", "A journal doesn't touch cash or bank ledgers. "
                            + "Use a contra, receipt or payment voucher.");
                }
            }
            case "CONTRA" -> {
                if (lines.size() != 2 || !lines.stream().allMatch(Line::money)) {
                    throw invalid("ACCOUNTING_CONTRA_INVALID", "A contra moves money between two cash or bank ledgers: "
                            + "one debit and one credit, both cash or bank.");
                }
            }
            case "RECEIPT" -> {
                if (!lines.stream().allMatch(l -> l.isDebit() == l.money())) {
                    throw invalid("ACCOUNTING_RECEIPT_INVALID",
                            "A receipt voucher debits cash or bank ledgers and credits other ledgers.");
                }
            }
            default -> {
                if (!lines.stream().allMatch(l -> l.isDebit() != l.money())) {
                    throw invalid("ACCOUNTING_PAYMENT_INVALID",
                            "A payment voucher credits cash or bank ledgers and debits other ledgers.");
                }
            }
        }
    }

    private static Set<UUID> ledgers(List<Line> lines, boolean debit) {
        return lines.stream().filter(l -> l.isDebit() == debit).map(l -> l.entry().ledgerId())
                .collect(Collectors.toSet());
    }

    private static MarunthagamException invalid(String code, String message) {
        return AccountingErrors.invalid(code, message, "lines");
    }
}
