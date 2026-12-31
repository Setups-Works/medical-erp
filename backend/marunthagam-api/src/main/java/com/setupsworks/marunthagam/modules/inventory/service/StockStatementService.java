package com.setupsworks.marunthagam.modules.inventory.service;

import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.domain.ValuationRules;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStatementStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStatementStore.Company;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStatementStore.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStatementStore.Totals;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.Attachment;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock and sales statement per company (/wholesale/stock-sales-statement, WHS-17): for one month, per medicine, the
 * opening stock, purchases, purchase returns, sales, sales returns, free quantity, other movements and the closing stock,
 * grouped by the medicine's manufacturer, for the distributor to give a company its secondary sales. Read only; needs
 * {@code inventory.statement.view}. The company can be emailed the file (CSV, which Excel opens) with
 * {@code inventory.statement.send}: only to the email on the company's master record, never to an address from the request.
 * Quantities are exact 4 dp text.
 */
@Service
public class StockStatementService {

    public static final String VIEW = "inventory.statement.view";
    public static final String SEND = "inventory.statement.send";
    static final List<String> HEADER = List.of("Company", "Medicine code", "Medicine", "Opening", "Purchase", "Purchase return",
            "Sales", "Sales return", "Free", "Other movements", "Closing");

    private final StockStatementStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;
    private final ReportExporter exporter;
    private final EmailSender email;
    private final AuditRecorder audit;
    private final Clock clock;

    StockStatementService(StockStatementStore store, StockStore stock, PermissionChecker permissions, ReportExporter exporter,
            EmailSender email, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
        this.exporter = exporter;
        this.email = email;
        this.audit = audit;
        this.clock = clock;
    }

    @Schema(name = "StockStatementRow")
    public record StatementRow(UUID itemId, String itemCode, String itemName, UUID manufacturerId, String manufacturerName,
            String opening, String purchase, String purchaseReturn, String sales, String salesReturn, String free,
            String other, String closing) {
    }

    @Schema(name = "StockStatementTotals")
    public record StatementTotals(long itemCount, String opening, String purchase, String purchaseReturn, String sales,
            String salesReturn, String free, String other, String closing) {
    }

    @Schema(name = "StockStatementPage")
    public record StatementPage(String month, LocalDate from, LocalDate to, boolean inProgress, List<StatementRow> items,
            StatementTotals totals, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "StockStatementSent")
    public record Sent(String month, String companyName, long items) {
    }

    private record Period(YearMonth month, LocalDate from, LocalDate to, Instant start, Instant end, boolean inProgress) {
    }

    private Period period(YearMonth requested) {
        LocalDate today = StockRules.today(clock);
        YearMonth month = requested == null ? YearMonth.from(today) : requested;
        if (month.isAfter(YearMonth.from(today))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_STATEMENT_MONTH_INVALID",
                    "Pick this month or an earlier one: a statement can't cover the future.");
        }
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        return new Period(month, from, to, StockRules.startOfDay(from), ValuationRules.cutoff(to), month.equals(YearMonth.from(today)));
    }

    private void check(UUID tenantId, UUID branchId, UUID manufacturerId) {
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        if (manufacturerId != null && store.company(tenantId, manufacturerId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_STATEMENT_COMPANY_NOT_FOUND", "This company doesn't exist.");
        }
    }

    @Transactional(readOnly = true)
    public StatementPage statement(YearMonth requested, UUID branchId, UUID manufacturerId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Period p = period(requested);
        String search = StockService.search(q);
        check(tenantId, branchId, manufacturerId);
        String like = like(search);
        Totals totals = store.totals(tenantId, p.start(), p.end(), branchId, manufacturerId, like);
        long offset = (long) page * size;
        List<StatementRow> rows = offset >= totals.itemCount() ? List.of()
                : store.page(tenantId, p.start(), p.end(), branchId, manufacturerId, like, (int) offset, size).stream()
                        .map(StockStatementService::view).toList();
        return new StatementPage(p.month().toString(), p.from(), p.to(), p.inProgress(), rows,
                new StatementTotals(totals.itemCount(), StockRules.text(totals.opening()), StockRules.text(totals.purchase()),
                        StockRules.text(totals.purchaseReturn()), StockRules.text(totals.sales()), StockRules.text(totals.salesReturn()),
                        StockRules.text(totals.free()), StockRules.text(totals.other()), StockRules.text(totals.closing())),
                page, size, totals.itemCount(), StockService.pages(totals.itemCount(), size));
    }

    /** Every row of the filter as a CSV download (the shared exporter: row cap, audit entry). */
    public long export(YearMonth requested, UUID branchId, UUID manufacturerId, String q, ReportExporter.Sink sink) {
        permissions.require(VIEW);
        return exporter.export(exportOf(requested, branchId, manufacturerId, q), sink);
    }

    private Export exportOf(YearMonth requested, UUID branchId, UUID manufacturerId, String q) {
        UUID tenantId = TenantContext.requireTenantId();
        Period p = period(requested);
        String search = StockService.search(q);
        check(tenantId, branchId, manufacturerId);
        String like = like(search);
        java.util.Map<String, Object> filters = new java.util.LinkedHashMap<>();
        filters.put("month", p.month().toString());
        if (branchId != null) {
            filters.put("branchId", branchId);
        }
        if (manufacturerId != null) {
            filters.put("manufacturerId", manufacturerId);
        }
        if (search != null) {
            filters.put("q", search);
        }
        return new Export(VIEW, "stock-sales-statement-" + p.month(), "the stock and sales statement for " + p.month(), HEADER,
                () -> store.totals(tenantId, p.start(), p.end(), branchId, manufacturerId, like).itemCount(),
                (offset, limit) -> store.page(tenantId, p.start(), p.end(), branchId, manufacturerId, like, offset, limit)
                        .stream().map(StockStatementService::cells).toList(),
                filters);
    }

    /**
     * Emails the statement of one company to the address on its master record. Refused when the company has no email or no
     * mail server is configured (said in words, not pretended). The file is the same CSV as the download.
     */
    public Sent send(YearMonth requested, UUID manufacturerId, UUID branchId) {
        permissions.require(SEND);
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Company company = store.company(tenantId, manufacturerId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_STATEMENT_COMPANY_NOT_FOUND", "This company doesn't exist."));
        if (company.email() == null || company.email().isBlank()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_STATEMENT_NO_EMAIL",
                    company.name() + " has no email address. Add it on the company's page first.");
        }
        if (!email.enabled()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_STATEMENT_EMAIL_OFF",
                    "Email isn't set up for this business yet, so the statement can't be sent. Download it instead.");
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        String[] file = new String[1];
        long items = exporter.export(exportOf(requested, branchId, manufacturerId, null), (name, type) -> {
            file[0] = name;
            return bytes;
        });
        String month = period(requested).month().toString();
        email.send(new OutgoingEmail(company.email(), "Stock and sales statement for " + month,
                "Please find attached the stock and sales statement for " + month + " (" + items + " medicines).\n"
                        + "Columns: opening stock, purchase, purchase return, sales, sales return, free, other movements and closing stock, in units.",
                null, null, List.of(new Attachment(file[0], "text/csv", bytes.toByteArray())))
                .using("STOCK_STATEMENT", EmailSender.values("month", month, "count", items)));
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.REPORT, null,
                "Emailed the stock and sales statement for " + month + " to " + company.name()).after(
                        java.util.Map.of("month", month, "manufacturerId", manufacturerId, "rows", items)));
        return new Sent(month, company.name(), items);
    }

    private static String like(String search) {
        return search == null ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static StatementRow view(Row r) {
        return new StatementRow(r.itemId(), r.itemCode(), r.itemName(), r.manufacturerId(), r.manufacturerName(),
                StockRules.text(r.opening()), StockRules.text(r.purchase()), StockRules.text(r.purchaseReturn()),
                StockRules.text(r.sales()), StockRules.text(r.salesReturn()), StockRules.text(r.free()),
                StockRules.text(r.other()), StockRules.text(r.closing()));
    }

    private static List<String> cells(Row r) {
        return List.of(r.manufacturerName() == null ? "" : r.manufacturerName(), r.itemCode() == null ? "" : r.itemCode(),
                r.itemName(), StockRules.text(r.opening()), StockRules.text(r.purchase()), StockRules.text(r.purchaseReturn()),
                StockRules.text(r.sales()), StockRules.text(r.salesReturn()), StockRules.text(r.free()),
                StockRules.text(r.other()), StockRules.text(r.closing()));
    }
}
