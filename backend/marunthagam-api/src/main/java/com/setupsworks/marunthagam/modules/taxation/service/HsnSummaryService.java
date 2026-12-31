package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.Group;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.Grouped;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnCompanyOptionResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnSummaryOptionsResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnSummaryResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnSummaryRowResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnSummaryTotalsResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.GstReturnMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnSummaryRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HSN summary (/gst/hsn-summary, GST-02): outward supplies of a period grouped the way GSTR-1 table 12 groups them. A
 * read-only report that PREPARES a summary for review; it files nothing (root AGENTS.md rule 15). Nothing is audited
 * because nothing is written. The controller checks the permission. The grouping is {@link HsnSummaryRules}.
 */
@Service
public class HsnSummaryService {

    private final HsnSummaryRepository supplies;
    private final CompanyDirectory companies;
    private final HsnSummaryProperties properties;
    private final GstReturnMapper mapper;
    /** Stands for "any" where a query needs a value. */
    private static final UUID ANY = new UUID(0, 0);

    HsnSummaryService(HsnSummaryRepository supplies, CompanyDirectory companies,
            HsnSummaryProperties properties, GstReturnMapper mapper) {
        this.supplies = supplies;
        this.companies = companies;
        this.properties = properties;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public HsnSummaryResponse summary(LocalDate from, LocalDate to, UUID companyId, UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!HsnSummaryRules.orderValid(from, to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_HSN_SUMMARY_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        if (HsnSummaryRules.days(from, to) > properties.maxDays()) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_HSN_SUMMARY_WINDOW_TOO_LONG",
                    "Pick a period of at most " + properties.maxDays() + " days.").setProperty("field", "to");
        }
        if (companyId != null && supplies.countCompanies(tenantId, companyId) == 0) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "TAX_HSN_SUMMARY_COMPANY_NOT_FOUND",
                    "This company doesn't exist.");
        }
        if (branchId != null && supplies.branches(tenantId).stream().noneMatch(
                b -> b.getId().equals(branchId) && (companyId == null || companyId.equals(b.getCompanyId())))) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "TAX_HSN_SUMMARY_BRANCH_NOT_FOUND",
                    "This branch doesn't exist" + (companyId == null ? "." : " in that company."));
        }
        boolean anyCompany = companyId == null;
        boolean anyBranch = branchId == null;
        UUID company = anyCompany ? ANY : companyId;
        UUID branch = anyBranch ? ANY : branchId;
        Grouped grouped = HsnSummaryRules.group(supplies.lines(tenantId, from, to, anyCompany, company, anyBranch, branch)
                .stream().map(mapper::toItemLines).toList());
        long invoices = supplies.countInvoices(tenantId, from, to, anyCompany, company, anyBranch, branch);
        var t = grouped.totals();
        return new HsnSummaryResponse(from, to, companyId, branchId, grouped.groups().stream().map(HsnSummaryService::row).toList(),
                new HsnSummaryTotalsResponse(t.totalValue().toPlainString(), t.taxable().toPlainString(), t.cgst().toPlainString(),
                        t.sgst().toPlainString(), t.igst().toPlainString(), t.cess().toPlainString(),
                        t.totalTax().toPlainString(), invoices, t.lineCount(), t.missingHsnLines()));
    }

    @Transactional(readOnly = true)
    public HsnSummaryOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new HsnSummaryOptionsResponse(properties.maxDays(),
                companies.registrations().stream()
                        .map(c -> new HsnCompanyOptionResponse(c.id(), c.tradeName() == null || c.tradeName().isBlank()
                                ? c.legalName() : c.tradeName(), c.gstin(), c.primary()))
                        .toList(),
                supplies.branches(tenantId).stream().map(mapper::toOption).toList());
    }

    private static HsnSummaryRowResponse row(Group g) {
        return new HsnSummaryRowResponse(g.hsn(), g.missing(), g.description(), g.itemCount(), g.unitCode(), g.unitLabel(),
                g.rate().toPlainString(), g.lineCount(), g.totalQty().toPlainString(), g.totalValue().toPlainString(),
                g.taxable().toPlainString(), g.cgst().toPlainString(), g.sgst().toPlainString(),
                g.igst().toPlainString(), g.cess().toPlainString());
    }
}
