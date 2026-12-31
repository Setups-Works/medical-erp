package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.subscription.api.PlanSelection;
import com.setupsworks.marunthagam.modules.subscription.api.PlanSelection.Catalogue;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;

/**
 * The onboarding Plan step (PLT-14, step 12): the business chooses its plan. Tenancy only knows the edition the
 * business set up (its primary company; BOTH until a company is saved) and marks the step done; the plans, the trial
 * and every rule about them belong to {@code subscription}.
 */
@Service
public class PlanStepService {

    static final String STEP = "PLAN";

    private final PlanSelection selection;
    private final CompanyRepository companies;
    private final OnboardingService onboarding;

    PlanStepService(PlanSelection selection, CompanyRepository companies, OnboardingService onboarding) {
        this.selection = selection;
        this.companies = companies;
        this.onboarding = onboarding;
    }

    public Catalogue get() {
        return selection.catalogue(edition());
    }

    /** Starts (or switches) the trial and records the step as done; the tenant, edition and user come from the token. */
    public Catalogue chooseTrial(UUID planId, Long version) {
        Catalogue catalogue = selection.startTrial(planId, version, edition());
        onboarding.markDone(TenantContext.requireTenantId(), STEP);
        return catalogue;
    }

    private String edition() {
        return companies.findFirstByTenantIdAndPrimaryTrue(TenantContext.requireTenantId())
                .map(c -> c.getEdition()).orElse("BOTH");
    }
}
