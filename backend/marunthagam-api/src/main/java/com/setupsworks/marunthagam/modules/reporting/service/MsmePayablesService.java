package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.PartyTaxFacts;
import com.setupsworks.marunthagam.modules.party.api.PartyTaxFacts.MsmeSupplier;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bills to micro and small suppliers and the date the law wants them paid by (PTY-23): the supplier's agreed days (at most
 * the tenant's limit, MSMED Act s.15: 45) or the tenant's default without an agreement (15). The day of acceptance is taken
 * to be the bill date: this is a reminder, not a legal determination. The whole report is the tenant setting
 * {@code party.msme_tracking_enabled} (off until the CA confirms the limits).
 */
@Service
public class MsmePayablesService {

    public static final String VIEW = "party.outstanding.view";
    public static final String SETTING = "party.msme_tracking_enabled";
    private static final int MAX_BILLS = 500;

    private final PartyTaxFacts facts;
    private final SupplierOutstandingService outstanding;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final Clock clock;

    MsmePayablesService(PartyTaxFacts facts, SupplierOutstandingService outstanding, SettingsFacade settings,
            PermissionChecker permissions, Clock clock) {
        this.facts = facts;
        this.outstanding = outstanding;
        this.settings = settings;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Schema(name = "MsmePayableBill")
    public record Bill(UUID supplierId, String supplierName, String category, String udyamNo, UUID docId, String docNo,
            LocalDate docDate, int limitDays, LocalDate legalDueDate, String openAmount, long daysOverdue, boolean overdue) {
    }

    @Schema(name = "MsmePayablesReport")
    public record Report(LocalDate asOf, int defaultDays, int maxDays, String openTotal, String overdueTotal,
            int overdueCount, List<Bill> bills, List<String> notes) {
    }

    @Transactional(readOnly = true)
    public Report report(LocalDate asOfParam) {
        permissions.require(VIEW);
        if (!settings.flag(SETTING)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORT_MSME_OFF",
                    "MSME payment tracking is switched off. Turn it on in Settings first.");
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), java.time.ZoneId.of("Asia/Kolkata"));
        LocalDate asOf = asOfParam == null ? today : asOfParam;
        if (asOf.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORT_MSME_ASOF_INVALID", "Choose today or an earlier date.");
        }
        int defaultDays = settings.number("party.msme_default_days");
        int maxDays = settings.number("party.msme_max_days");
        UUID tenantId = TenantContext.requireTenantId();
        List<Bill> bills = new ArrayList<>();
        BigDecimal open = BigDecimal.ZERO;
        BigDecimal late = BigDecimal.ZERO;
        for (MsmeSupplier s : facts.msmeSuppliers(tenantId)) {
            int limit = Math.min(s.agreementDays() == null ? defaultDays : s.agreementDays(), maxDays);
            for (var b : outstanding.compute(s.id(), asOf, null, 0, MAX_BILLS).bills()) {
                LocalDate legal = b.docDate().plusDays(limit);
                long over = Math.max(0, ChronoUnit.DAYS.between(legal, asOf));
                BigDecimal amount = new BigDecimal(b.openAmount());
                open = open.add(amount);
                if (over > 0) {
                    late = late.add(amount);
                }
                bills.add(new Bill(s.id(), s.name(), s.category(), s.udyamNo(), b.docId(), b.docNo(), b.docDate(), limit,
                        legal, b.openAmount(), over, over > 0));
            }
        }
        bills.sort(Comparator.comparingLong(Bill::daysOverdue).reversed().thenComparing(Bill::legalDueDate)
                .thenComparing(Bill::supplierName, String.CASE_INSENSITIVE_ORDER).thenComparing(Bill::docNo));
        return new Report(asOf, defaultDays, maxDays, open.setScale(4).toPlainString(), late.setScale(4).toPlainString(),
                (int) bills.stream().filter(Bill::overdue).count(), bills,
                List.of("The day of acceptance is taken as the bill date. Payments are counted as the outstanding pages count them.",
                        "Late payment to a micro or small supplier carries compound interest (MSMED Act s.16) and the amount is not deductible until paid (Income Tax s.43B(h)). Your accountant confirms the figures."));
    }
}
