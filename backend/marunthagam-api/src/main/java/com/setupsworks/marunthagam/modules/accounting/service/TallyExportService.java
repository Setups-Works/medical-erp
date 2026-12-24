package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherExportQueries;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherExportQueries.Ledger;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

/** ACC-10 / INT-03: ledgers and vouchers as Tally import XML. */
@Service
public class TallyExportService {

    public static final String EXPORT = "accounting.integration.export";
    private static final int MAX = 20_000;
    private static final DateTimeFormatter TALLY_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final VoucherExportQueries queries;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    TallyExportService(VoucherExportQueries queries, PermissionChecker permissions, AuditRecorder audit) {
        this.queries = queries;
        this.permissions = permissions;
        this.audit = audit;
    }

    public record File(String filename, byte[] bytes) {
    }

    @Transactional
    public File masters() {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        StringBuilder messages = new StringBuilder();
        for (Ledger l : queries.ledgers(tenantId)) {
            messages.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\"><LEDGER NAME=\"").append(escape(l.name()))
                    .append("\" ACTION=\"Create\"><NAME>").append(escape(l.name())).append("</NAME><PARENT>")
                    .append(escape(group(l))).append("</PARENT></LEDGER></TALLYMESSAGE>\n");
        }
        return file(tenantId, "All Masters", "tally-ledgers.xml", messages, "Exported ledgers for Tally");
    }

    @Transactional
    public File vouchers(LocalDate from, LocalDate to) {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        requirePeriod(from, to);
        var all = queries.vouchers(tenantId, from, to, false, MAX + 1);
        if (all.size() > MAX) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_EXPORT_TOO_LARGE",
                    "That is more than " + MAX + " vouchers. Choose a shorter period.").setProperty("field", "to");
        }
        Map<UUID, String> names = queries.ledgers(tenantId).stream()
                .collect(Collectors.toMap(Ledger::id, Ledger::name));
        StringBuilder messages = new StringBuilder();
        for (var v : all) {
            String type = tallyType(v.type());
            // REMOTEID lets Tally recognise a voucher it has already imported.
            messages.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\"><VOUCHER REMOTEID=\"").append(v.id())
                    .append("\" VCHTYPE=\"").append(type).append("\" ACTION=\"Create\"><DATE>")
                    .append(TALLY_DATE.format(v.date())).append("</DATE><VOUCHERTYPENAME>").append(type)
                    .append("</VOUCHERTYPENAME><NARRATION>").append(escape(v.narration()))
                    .append("</NARRATION>");
            for (var line : v.lines()) {
                // Tally's sign rule: a debit is "deemed positive" and carries a negative amount.
                boolean debit = "DR".equals(line.side());
                String amount = line.amount().setScale(2, RoundingMode.HALF_UP).toPlainString();
                messages.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>").append(escape(names.get(line.ledgerId())))
                        .append("</LEDGERNAME><ISDEEMEDPOSITIVE>").append(debit ? "Yes" : "No")
                        .append("</ISDEEMEDPOSITIVE><AMOUNT>").append(debit ? "-" : "").append(amount)
                        .append("</AMOUNT></ALLLEDGERENTRIES.LIST>");
            }
            messages.append("</VOUCHER></TALLYMESSAGE>\n");
        }
        return file(tenantId, "Vouchers", "tally-vouchers-" + from + "-" + to + ".xml", messages,
                "Exported " + all.size() + " vouchers for Tally");
    }

    static void requirePeriod(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 366) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_PERIOD_INVALID",
                    "Choose a period of a year or less.").setProperty("field", "to");
        }
    }

    private File file(UUID tenantId, String report, String name, StringBuilder messages, String summary) {
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.REPORT, tenantId, summary));
        String xml = "<ENVELOPE><HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER><BODY><IMPORTDATA>"
                + "<REQUESTDESC><REPORTNAME>" + report + "</REPORTNAME></REQUESTDESC><REQUESTDATA>\n" + messages
                + "</REQUESTDATA></IMPORTDATA></BODY></ENVELOPE>\n";
        return new File(name, xml.getBytes(StandardCharsets.UTF_8));
    }

    /** Tally's built-in group for a ledger. */
    static String group(Ledger l) {
        if (l.partyType() != null) {
            return "SUPPLIER".equals(l.partyType()) ? "Sundry Creditors" : "Sundry Debtors";
        }
        String code = (l.kind() + " " + (l.groupCode() == null ? "" : l.groupCode())).toUpperCase(java.util.Locale.ROOT);
        for (var rule : List.of(Map.entry("CASH", "Cash-in-Hand"), Map.entry("BANK", "Bank Accounts"),
                Map.entry("GST", "Duties & Taxes"), Map.entry("TAX", "Duties & Taxes"),
                Map.entry("SALES", "Sales Accounts"), Map.entry("PURCHASE", "Purchase Accounts"),
                Map.entry("CAPITAL", "Capital Account"), Map.entry("STOCK", "Stock-in-Hand"))) {
            if (code.contains(rule.getKey())) {
                return rule.getValue();
            }
        }
        return switch (l.nature() == null ? "" : l.nature()) {
            case "ASSET" -> "Current Assets";
            case "LIABILITY" -> "Current Liabilities";
            case "EQUITY" -> "Capital Account";
            case "INCOME" -> l.grossProfit() ? "Direct Incomes" : "Indirect Incomes";
            case "EXPENSE" -> l.grossProfit() ? "Direct Expenses" : "Indirect Expenses";
            default -> "Suspense A/c";
        };
    }

    static String tallyType(String type) {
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

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\p{Cntrl}]", " ").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
