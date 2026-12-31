package com.setupsworks.marunthagam.modules.accounting.service;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.domain.VoucherEntry;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.Exported;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ACC-10 / INT-03: ledgers and vouchers as Tally import XML. */
@Service
public class TallyExportService {

    private static final int MAX = 20_000;
    private static final int PERIOD_DAYS_MAX = 366;
    private static final DateTimeFormatter TALLY_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final LedgerAccountRepository ledgers;
    private final VoucherRepository vouchers;
    private final AuditRecorder audit;

    TallyExportService(LedgerAccountRepository ledgers, VoucherRepository vouchers, AuditRecorder audit) {
        this.ledgers = ledgers;
        this.vouchers = vouchers;
        this.audit = audit;
    }

    public record File(String filename, byte[] bytes) {
    }

    @Transactional
    public File masters() {
        UUID tenantId = TenantContext.requireTenantId();
        StringBuilder messages = new StringBuilder();
        for (Exported l : ledgers.findForExport(tenantId)) {
            messages.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\"><LEDGER NAME=\"").append(escape(l.getName()))
                    .append("\" ACTION=\"Create\"><NAME>").append(escape(l.getName())).append("</NAME><PARENT>")
                    .append(escape(TallyGroups.of(l))).append("</PARENT></LEDGER></TALLYMESSAGE>\n");
        }
        return file(tenantId, "All Masters", "tally-ledgers.xml", messages, "Exported ledgers for Tally");
    }

    @Transactional
    public File vouchers(LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        requirePeriod(from, to);
        if (vouchers.countByTenantIdAndDateBetween(tenantId, from, to) > MAX) {
            throw AccountingErrors.refused("ACCOUNTING_EXPORT_TOO_LARGE",
                    "That is more than " + MAX + " vouchers. Choose a shorter period.").setProperty("field", "to");
        }
        List<Voucher> all = vouchers.findWithEntries(tenantId, from, to);
        Map<UUID, String> names = ledgers.findForExport(tenantId).stream()
                .collect(Collectors.toMap(Exported::getId, Exported::getName));
        StringBuilder messages = new StringBuilder();
        all.forEach(v -> append(messages, v, names));
        return file(tenantId, "Vouchers", "tally-vouchers-" + from + "-" + to + ".xml", messages,
                "Exported " + all.size() + " vouchers for Tally");
    }

    private static void append(StringBuilder messages, Voucher v, Map<UUID, String> names) {
        String type = TallyGroups.voucherType(v.getVoucherType());
        // REMOTEID lets Tally recognise a voucher it has already imported.
        messages.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\"><VOUCHER REMOTEID=\"").append(v.getId())
                .append("\" VCHTYPE=\"").append(type).append("\" ACTION=\"Create\"><DATE>")
                .append(TALLY_DATE.format(v.getDate())).append("</DATE><VOUCHERTYPENAME>").append(type)
                .append("</VOUCHERTYPENAME><NARRATION>").append(escape(v.getNarration())).append("</NARRATION>");
        for (VoucherEntry line : v.getEntries()) {
            // Tally's sign rule: a debit is "deemed positive" and carries a negative amount.
            boolean debit = "DR".equals(line.getSide());
            messages.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>").append(escape(names.get(line.getLedgerId())))
                    .append("</LEDGERNAME><ISDEEMEDPOSITIVE>").append(debit ? "Yes" : "No")
                    .append("</ISDEEMEDPOSITIVE><AMOUNT>").append(debit ? "-" : "")
                    .append(AmountText.two(line.getAmount())).append("</AMOUNT></ALLLEDGERENTRIES.LIST>");
        }
        messages.append("</VOUCHER></TALLYMESSAGE>\n");
    }

    static void requirePeriod(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > PERIOD_DAYS_MAX) {
            throw AccountingErrors.invalid("ACCOUNTING_PERIOD_INVALID", "Choose a period of a year or less.", "to");
        }
    }

    private File file(UUID tenantId, String report, String name, StringBuilder messages, String summary) {
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.REPORT, tenantId, summary));
        String xml = "<ENVELOPE><HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER><BODY><IMPORTDATA>"
                + "<REQUESTDESC><REPORTNAME>" + report + "</REPORTNAME></REQUESTDESC><REQUESTDATA>\n" + messages
                + "</REQUESTDATA></IMPORTDATA></BODY></ENVELOPE>\n";
        return new File(name, xml.getBytes(StandardCharsets.UTF_8));
    }

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\p{Cntrl}]", " ").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
