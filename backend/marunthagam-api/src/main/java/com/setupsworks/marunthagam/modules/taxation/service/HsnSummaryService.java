package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.Group;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.Grouped;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnSummaryStore;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HSN summary (/gst/hsn-summary, GST-02): outward supplies of a period grouped the way GSTR-1 table 12 groups them. A
 * read-only report that PREPARES a summary for review; it files nothing (root AGENTS.md rule 15). Nothing is audited
 * because nothing is written. Needs {@code taxation.report.view}. The grouping is {@link HsnSummaryRules}.
 */
@Service
public class HsnSummaryService {

    public static final String VIEW = "taxation.report.view";

    private final HsnSummaryStore store;
    private final CompanyDirectory companies;
    private final PermissionChecker permissions;
    private final HsnSummaryProperties properties;

    HsnSummaryService(HsnSummaryStore store, CompanyDirectory companies, PermissionChecker permissions,
            HsnSummaryProperties properties) {
        this.store = store;
        this.companies = companies;
        this.permissions = permissions;
        this.properties = properties;
    }

    /**
     * One row. Money and quantity are decimal strings at 4 dp, {@code rate} text at 2 dp or more. {@code hsn} is null and
     * {@code missing} true for the row of lines whose medicine has no HSN. {@code unitCode} / {@code unitLabel} are null
     * when the medicine has no unit. {@code cess} is always 0 (a sales line has no cess column).
     */
    public record HsnSummaryRow(String hsn, boolean missing, String description, int itemCount, String unitCode,
            String unitLabel, String rate, long lineCount, String totalQty, String totalValue, String taxable,
            String cgst, String sgst, String igst, String cess) {
    }

    public record HsnSummaryTotals(String totalValue, String taxable, String cgst, String sgst, String igst, String cess,
            String totalTax, long invoiceCount, long lineCount, long missingHsnLines) {
    }

    /** Not paged: the window is capped, and rows are one per HSN, unit and rate. */
    public record HsnSummary(LocalDate from, LocalDate to, UUID companyId, UUID branchId, List<HsnSummaryRow> items,
            HsnSummaryTotals totals) {
    }

    public record HsnCompanyOption(UUID id, String name, String gstin, boolean primary) {
    }

    public record HsnBranchOption(UUID id, UUID companyId, String name, String code, boolean headOffice) {
    }

    public record HsnSummaryOptions(int maxDays, List<HsnCompanyOption> companies, List<HsnBranchOption> branches) {
    }

    @Transactional(readOnly = true)
    public HsnSummary summary(LocalDate from, LocalDate to, UUID companyId, UUID branchId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (!HsnSummaryRules.orderValid(from, to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_HSN_SUMMARY_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        if (HsnSummaryRules.days(from, to) > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_HSN_SUMMARY_WINDOW_TOO_LONG",
                    "Pick a period of at most " + properties.maxDays() + " days.").setProperty("field", "to");
        }
        if (companyId != null && !store.companyExists(tenantId, companyId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TAX_HSN_SUMMARY_COMPANY_NOT_FOUND",
                    "This company doesn't exist.");
        }
        if (branchId != null && !store.branchExists(tenantId, branchId, companyId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TAX_HSN_SUMMARY_BRANCH_NOT_FOUND",
                    "This branch doesn't exist" + (companyId == null ? "." : " in that company."));
        }
        Grouped grouped = HsnSummaryRules.group(store.lines(tenantId, from, to, companyId, branchId));
        long invoices = store.invoiceCount(tenantId, from, to, companyId, branchId);
        var t = grouped.totals();
        return new HsnSummary(from, to, companyId, branchId, grouped.groups().stream().map(HsnSummaryService::row).toList(),
                new HsnSummaryTotals(t.totalValue().toPlainString(), t.taxable().toPlainString(), t.cgst().toPlainString(),
                        t.sgst().toPlainString(), t.igst().toPlainString(), t.cess().toPlainString(),
                        t.totalTax().toPlainString(), invoices, t.lineCount(), t.missingHsnLines()));
    }

    @Transactional(readOnly = true)
    public HsnSummaryOptions options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new HsnSummaryOptions(properties.maxDays(),
                companies.registrations().stream()
                        .map(c -> new HsnCompanyOption(c.id(), c.tradeName() == null || c.tradeName().isBlank()
                                ? c.legalName() : c.tradeName(), c.gstin(), c.primary()))
                        .toList(),
                store.branches(tenantId).stream()
                        .map(b -> new HsnBranchOption(b.id(), b.companyId(), b.name(), b.code(), b.headOffice()))
                        .toList());
    }

    private static HsnSummaryRow row(Group g) {
        return new HsnSummaryRow(g.hsn(), g.missing(), g.description(), g.itemCount(), g.unitCode(), g.unitLabel(),
                g.rate().toPlainString(), g.lineCount(), g.totalQty().toPlainString(), g.totalValue().toPlainString(),
                g.taxable().toPlainString(), g.cgst().toPlainString(), g.sgst().toPlainString(),
                g.igst().toPlainString(), g.cess().toPlainString());
    }
}
