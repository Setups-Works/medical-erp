package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.api.Tds;
import com.setupsworks.marunthagam.modules.accounting.domain.TaxDeduction;
import com.setupsworks.marunthagam.modules.accounting.domain.TaxSection;
import com.setupsworks.marunthagam.modules.accounting.dto.request.TaxDeductionRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.TaxSectionRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TaxDeductionResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TaxSectionResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.FinanceRegisterMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.TaxDeductionRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.TaxSectionRepository;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** TDS / TCS section and rate masters and the deductions worked out from them (ACX-06). Rates are the business's entries. */
@Service
public class TaxSectionService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int CODE_MAX = 20;
    private static final int NAME_MAX = 120;
    private static final Set<String> KINDS = Set.of("TDS", "TCS");
    private static final Limit LISTED = Limit.of(200);

    private final TaxSectionRepository sections;
    private final TaxDeductionRepository deductions;
    private final LedgerAccountRepository ledgers;
    private final RegisterPoster books;
    private final FinanceRegisterMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    TaxSectionService(TaxSectionRepository sections, TaxDeductionRepository deductions,
            LedgerAccountRepository ledgers, RegisterPoster books, FinanceRegisterMapper mapper, AuditRecorder audit,
            Clock clock) {
        this.sections = sections;
        this.deductions = deductions;
        this.ledgers = ledgers;
        this.books = books;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TaxSectionResponse> sections() {
        return allSections(TenantContext.requireTenantId());
    }

    private List<TaxSectionResponse> allSections(UUID tenantId) {
        return sections.findByTenantIdOrderByKindAscCodeAscEffectiveFromDesc(tenantId).stream()
                .map(mapper::toSection).toList();
    }

    @Transactional
    public List<TaxSectionResponse> addSection(TaxSectionRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        if (r.id() == null || r.effectiveFrom() == null || !RegisterPoster.isText(r.code(), CODE_MAX)
                || !RegisterPoster.isText(r.name(), NAME_MAX) || r.kind() == null || !KINDS.contains(r.kind())
                || !RegisterPoster.isRate(r.ratePct()) || r.threshold() == null || r.threshold().signum() < 0) {
            throw invalid("Enter the type, code, name, rate, threshold and start date.");
        }
        if (!sections.existsByTenantIdAndId(tenantId, r.id())) {
            String code = r.code().trim();
            if (sections.existsByTenantIdAndKindAndCodeAndEffectiveFrom(tenantId, r.kind(), code, r.effectiveFrom())) {
                throw invalid("That section already has a rate from this date.");
            }
            sections.saveAndFlush(new TaxSection(r.id(), tenantId, r.kind(), code, r.name().trim(),
                    RegisterPoster.kept(r.ratePct()), RegisterPoster.kept(r.threshold()), r.effectiveFrom(),
                    TenantContext.userId().orElse(null), clock.instant()));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TAX_SECTION, r.id().toString(),
                    "Added " + r.kind() + " section " + code));
        }
        return allSections(tenantId);
    }

    @Transactional(readOnly = true)
    public List<TaxDeductionResponse> deductions() {
        return latestDeductions(TenantContext.requireTenantId());
    }

    private List<TaxDeductionResponse> latestDeductions(UUID tenantId) {
        return deductions.findLatest(tenantId, LISTED).stream().map(mapper::toDeduction).toList();
    }

    /** Works out the tax above the section's threshold for the April to March year and posts Dr party, Cr TDS / TCS payable. */
    @Transactional
    public List<TaxDeductionResponse> deduct(TaxDeductionRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        if (r.id() == null || r.sectionId() == null || r.ledgerId() == null || r.date() == null
                || !RegisterPoster.isPositive(r.amount()) || r.date().isAfter(today())) {
            throw invalid("Choose the section, the account, a date up to today and an amount above zero.");
        }
        // The section is held, so the total before this one can't change under it.
        Optional<TaxSection> held = sections.findForUpdate(tenantId, r.sectionId());
        if (deductions.existsByTenantIdAndId(tenantId, r.id())) {
            return latestDeductions(tenantId);
        }
        TaxSection section = held.orElseThrow(() -> invalid("We couldn’t find that section."));
        if (section.getEffectiveFrom().isAfter(r.date()) || sections.hasNewer(tenantId, section.getKind(),
                section.getCode(), section.getEffectiveFrom(), r.date())) {
            throw invalid("Choose the rate that applies on that date.");
        }
        if (ledgers.findByTenantIdAndId(tenantId, r.ledgerId()).isEmpty()) {
            throw invalid("We couldn’t find that account.");
        }
        LocalDate yearStart = IndianYear.startOf(r.date());
        BigDecimal before = Decimals.orZero(deductions.sumAmounts(tenantId, r.ledgerId(), section.getKind(),
                section.getCode(), yearStart, yearStart.plusYears(1)));
        BigDecimal amount = RegisterPoster.kept(r.amount());
        BigDecimal tax = Tds.compute(before, amount, section.getThreshold(), section.getRatePct()).tds();
        deductions.saveAndFlush(new TaxDeduction(r.id(), tenantId, section.getId(), r.ledgerId(), r.date(), amount, tax,
                TenantContext.userId().orElse(null), clock.instant()));
        String name = section.getKind() + " " + section.getCode();
        if (tax.signum() > 0) {
            books.post(tenantId, section.getKind() + "_DEDUCTION", r.date(), r.id(), name,
                    List.of(new Entry(r.ledgerId(), "DR", tax),
                            books.credit(tenantId, section.getKind() + "_PAYABLE", tax)));
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TAX_DEDUCTION, r.id().toString(),
                name + " deduction"));
        return latestDeductions(tenantId);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static MarunthagamException invalid(String message) {
        return AccountingErrors.invalid("ACCOUNTING_TAX_INVALID", message);
    }
}
