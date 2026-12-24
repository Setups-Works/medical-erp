package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.CompanySetUp;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.tenancy.domain.Branch;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.FinancialYear;
import com.setupsworks.marunthagam.modules.tenancy.domain.PracticeSession;
import com.setupsworks.marunthagam.modules.tenancy.domain.Tenant;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.FinancialYearRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.PracticeCompanyStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.PracticeSessionRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Makes and closes the practice company of a practice session (AUT-12). {@link #create} and {@link #close} write another
 * tenant's rows, so {@link PracticeService} calls them in a transaction opened inside {@code TenantContext.callAsSystem}.
 */
@Component
class PracticeCompanyService implements PracticeCompanies {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int MAX_NAME = 90;
    private static final String MADE_UP_PAN = "ABCDE1234F";
    private static final String NO_ADDRESS = "Practice address";

    private final PracticeCompanyStore store;
    private final PracticeSessionRepository sessions;
    private final TenantRepository tenants;
    private final TenantFacade tenantFacade;
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final FinancialYearRepository financialYears;
    private final List<PracticeSeeder> seeders;
    private final OnboardingProperties properties;
    private final EditionService editions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PracticeCompanyService(PracticeCompanyStore store, PracticeSessionRepository sessions, TenantRepository tenants,
            TenantFacade tenantFacade, CompanyRepository companies, BranchRepository branches,
            FinancialYearRepository financialYears, List<PracticeSeeder> seeders, OnboardingProperties properties,
            EditionService editions, ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.sessions = sessions;
        this.tenants = tenants;
        this.tenantFacade = tenantFacade;
        this.companies = companies;
        this.branches = branches;
        this.financialYears = financialYears;
        this.seeders = seeders;
        this.properties = properties;
        this.editions = editions;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public boolean isPractice(UUID tenantId) {
        return store.isPractice(tenantId);
    }

    @Override
    public Optional<UUID> open(UUID tenantId) {
        return sessions.findFirstByTenantIdAndStatus(tenantId, PracticeSession.Status.ACTIVE)
                .map(PracticeSession::getPracticeTenantId);
    }

    /** The whole company or nothing: tenant, company, branch, books, number series, chart of accounts and sample data. */
    UUID create(UUID source, UUID by) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        Tenant real = tenants.findById(source).orElseThrow();
        Optional<Company.Details> main = companies.findFirstByTenantIdAndPrimaryTrue(source).map(Company::details);
        String state = main.map(Company.Details::stateCode).or(() -> Optional.ofNullable(real.getStateCode()))
                .orElseGet(() -> tenantFacade.activeStates().get(0).code());

        String name = real.getName();
        Tenant practice = tenants.findById(tenantFacade.createTenant(
                (name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name) + " (practice)")).orElseThrow();
        UUID tenantId = practice.getId();
        practice.recordSignup(state, null, null, null);
        practice.updateBusinessProfile(real.businessProfile(), now);
        practice.goLive(today, now); // no set-up checklist, and no practice inside practice
        tenants.saveAndFlush(practice);
        store.link(tenantId, source, "practice@practice.invalid", by, now);

        // Unregistered, with a made-up PAN: a practice bill can never carry the shop's own GSTIN.
        Company company = Company.primary(tenantId, by, now);
        String pin = main.map(Company.Details::pin).orElse("600001");
        String city = main.map(Company.Details::city).orElse("Practice city");
        company.update(new Company.Details("UNREGISTERED", null, practice.getName(), null, MADE_UP_PAN, NO_ADDRESS, null, pin,
                city, null, state, null, null));
        // Same menus as the real business; the tour bills at the counter, so a wholesaler gets both sides here.
        String edition = editions.code();
        company.setEdition(EditionService.WHOLESALE.equals(edition) ? EditionService.BOTH : edition);
        companies.saveAndFlush(company);
        Branch branch = Branch.of(tenantId, company.getId(), true, by, now);
        branch.update(new Branch.Details("Practice shop", "PRAC", NO_ADDRESS, null, pin, city, null, state));
        branches.saveAndFlush(branch);
        LocalDate start = LocalDate.of(today.getYear(), properties.financialYearStartMonth(), 1);
        start = start.isAfter(today) ? start.minusYears(1) : start;
        FinancialYear year = FinancialYear.open(tenantId, company.getId(), by, now);
        year.update(start, start.plusYears(1).minusDays(1), start);
        financialYears.saveAndFlush(year);
        store.insertSeries(tenantId, branch.getId(), year.getId(), by, now);

        var sample = new PracticeSeeder.Company(tenantId, branch.getId(), state, start, by, now, store.sampleItems(today),
                store.sampleParties());
        // Audit entries of the seeding belong to the practice company; the connection still bypasses row-level security.
        TenantContext.callAs(tenantId, by, () -> {
            events.publishEvent(new CompanySetUp(tenantId));
            seeders.forEach(s -> s.seed(sample));
            return null;
        });
        return tenantId;
    }

    void close(UUID practiceTenantId, UUID by) {
        store.close(practiceTenantId, by, clock.instant());
    }
}
