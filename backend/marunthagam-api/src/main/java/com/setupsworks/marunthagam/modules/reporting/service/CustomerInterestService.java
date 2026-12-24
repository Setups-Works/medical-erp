package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.api.Interest;
import com.setupsworks.marunthagam.modules.party.api.PartyInterestTerms;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerOutstandingService.OutstandingInvoice;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The interest a customer owes on overdue invoices (PTY-29): for each open invoice past its due date, the party's rate on
 * the open amount for the days overdue, on the party's basis. Simple interest is amount x rate x days / 365 (or 360);
 * compound is monthly on whole 30-day months overdue (builder's choice, a CA to confirm). The report only works the
 * amounts out; no interest document is raised, because there is no sales debit note to carry it yet. Interest is part of
 * the value of supply and carries GST when charged (R-06), so these figures are before GST. Needs
 * {@code party.outstanding.view}, the tenant setting {@code party.interest_enabled}, and an interest set on the party.
 */
@Service
public class CustomerInterestService {

    private static final BigDecimal DAYS_365 = new BigDecimal("365");
    private static final BigDecimal DAYS_360 = new BigDecimal("360");

    private final CustomerOutstandingService outstanding;
    private final PartyInterestTerms terms;
    private final PartyAdjustmentDocs adjustments;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;

    CustomerInterestService(CustomerOutstandingService outstanding, PartyInterestTerms terms, SettingsFacade settings,
            PermissionChecker permissions, PartyAdjustmentDocs adjustments) {
        this.adjustments = adjustments;
        this.outstanding = outstanding;
        this.terms = terms;
        this.settings = settings;
        this.permissions = permissions;
    }

    @Schema(name = "CustomerInterestLine")
    public record InterestLine(UUID docId, String docNo, LocalDate dueDate, String openAmount, long daysOverdue,
            String interest) {
    }

    @Schema(name = "CustomerInterestReport")
    public record InterestReport(UUID customerId, String customerName, LocalDate asOf, String ratePct, String basis,
            List<InterestLine> lines, String totalOverdue, String totalInterest, List<String> notes) {
    }

    @Transactional(readOnly = true)
    public InterestReport report(UUID customerId, LocalDate asOf) {
        permissions.require(CustomerOutstandingService.VIEW);
        if (!settings.flag("party.interest_enabled")) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORTING_INTEREST_OFF",
                    "Interest on overdue is switched off. Turn it on in Settings first.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        var page = outstanding.outstanding(customerId, asOf, null, 0, 200);
        var t = terms.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "REPORTING_INTEREST_NOT_SET", "No interest rate is set for this customer. Set it on the customer's page."));
        List<InterestLine> lines = new ArrayList<>();
        BigDecimal totalOpen = BigDecimal.ZERO;
        BigDecimal totalInterest = BigDecimal.ZERO;
        // An interest note carries no interest of its own: interest is not charged on interest.
        var noteIds = adjustments.interestNoteIds(tenantId, customerId);
        for (OutstandingInvoice i : page.invoices()) {
            if (i.daysOverdue() <= 0 || noteIds.contains(i.docId())) {
                continue;
            }
            BigDecimal open = new BigDecimal(i.openAmount());
            BigDecimal days = BigDecimal.valueOf(i.daysOverdue());
            BigDecimal interest = switch (t.basis()) {
                case "SIMPLE_360" -> Interest.simple(open, t.ratePct(), days, DAYS_360);
                case "COMPOUND_MONTHLY" -> Interest.compoundMonthly(open, t.ratePct(), (int) (i.daysOverdue() / 30));
                default -> Interest.simple(open, t.ratePct(), days, DAYS_365);
            };
            totalOpen = totalOpen.add(open);
            totalInterest = totalInterest.add(interest);
            lines.add(new InterestLine(i.docId(), i.docNo(), i.dueDate(), money(open), i.daysOverdue(), money(interest)));
        }
        List<String> notes = new ArrayList<>();
        notes.add("Interest is worked out before GST. When charged it is part of the value of supply and carries GST at the rate of the goods (R-06).");
        if (page.totalItems() > page.invoices().size()) {
            notes.add("Only the first " + page.invoices().size() + " open invoices are counted.");
        }
        if ("COMPOUND_MONTHLY".equals(t.basis())) {
            notes.add("Compound interest counts whole 30-day months overdue.");
        }
        return new InterestReport(customerId, page.customer().name(), page.asOf(), t.ratePct().stripTrailingZeros().toPlainString(),
                t.basis(), lines, money(totalOpen), money(totalInterest), notes);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
