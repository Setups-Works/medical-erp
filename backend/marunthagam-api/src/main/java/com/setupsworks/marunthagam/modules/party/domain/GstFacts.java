package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** What the GST portal said about a {@link Party}'s GSTIN (PTY-15); null when it was never checked. */
@Embeddable
public record GstFacts(@Column(name = "gst_status") String status, @Column(name = "gst_legal_name") String legalName,
        @Column(name = "gst_cancelled_on") LocalDate cancelledOn, @Column(name = "gst_checked_at") Instant checkedAt,
        @Column(name = "gst_source") String source) {
}
