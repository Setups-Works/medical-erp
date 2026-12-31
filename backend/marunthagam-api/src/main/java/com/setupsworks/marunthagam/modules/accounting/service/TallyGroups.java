package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.Exported;

/** The names Tally has built in for the groups of ledgers and the types of vouchers. */
final class TallyGroups {

    /** The first word found in a ledger's kind and group code decides. */
    private static final List<Map.Entry<String, String>> BY_WORD = List.of(Map.entry("CASH", "Cash-in-Hand"),
            Map.entry("BANK", "Bank Accounts"), Map.entry("GST", "Duties & Taxes"), Map.entry("TAX", "Duties & Taxes"),
            Map.entry("SALES", "Sales Accounts"), Map.entry("PURCHASE", "Purchase Accounts"),
            Map.entry("CAPITAL", "Capital Account"), Map.entry("STOCK", "Stock-in-Hand"));

    private TallyGroups() {
    }

    static String of(Exported ledger) {
        if (ledger.getPartyType() != null) {
            return "SUPPLIER".equals(ledger.getPartyType()) ? "Sundry Creditors" : "Sundry Debtors";
        }
        String code = (ledger.getKind() + " " + (ledger.getGroupCode() == null ? "" : ledger.getGroupCode()))
                .toUpperCase(Locale.ROOT);
        return BY_WORD.stream().filter(rule -> code.contains(rule.getKey())).map(Map.Entry::getValue).findFirst()
                .orElseGet(() -> byNature(ledger));
    }

    private static String byNature(Exported ledger) {
        String directly = Boolean.TRUE.equals(ledger.getGrossProfit()) ? "Direct" : "Indirect";
        return switch (ledger.getNature() == null ? "" : ledger.getNature()) {
            case "ASSET" -> "Current Assets";
            case "LIABILITY" -> "Current Liabilities";
            case "EQUITY" -> "Capital Account";
            case "INCOME" -> directly + " Incomes";
            case "EXPENSE" -> directly + " Expenses";
            default -> "Suspense A/c";
        };
    }

    static String voucherType(String type) {
        for (String known : List.of("Sales", "Purchase", "Receipt", "Payment", "Contra")) {
            if (type.equalsIgnoreCase(known)) {
                return known;
            }
        }
        return switch (type) {
            case "CREDIT_NOTE", "SALES_RETURN" -> "Credit Note";
            case "DEBIT_NOTE", "PURCHASE_RETURN" -> "Debit Note";
            default -> "Journal";
        };
    }
}
