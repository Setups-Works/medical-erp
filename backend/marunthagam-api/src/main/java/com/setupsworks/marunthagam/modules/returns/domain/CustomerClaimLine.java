package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "customer_claim_line")
public class CustomerClaimLine extends ClaimLine {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false, updatable = false)
    private CustomerClaim claim;

    protected CustomerClaimLine() {
    }

    CustomerClaimLine(CustomerClaim claim, int lineNo, Claim.LineContent content, UUID by, Instant now) {
        super(claim.getTenantId(), lineNo, content, by, now);
        this.claim = claim;
    }

    public CustomerClaim getClaim() {
        return claim;
    }
}
