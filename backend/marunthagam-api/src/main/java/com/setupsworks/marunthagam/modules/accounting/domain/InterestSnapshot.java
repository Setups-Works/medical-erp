package com.setupsworks.marunthagam.modules.accounting.domain;

import java.util.List;

/** What an interest note was worked out from, as it stood when it was issued. Money is text with 2 decimals. */
public record InterestSnapshot(String alreadyCharged, String totalInterest, List<Line> lines) {

    /** {@code dueDate}: an ISO date. */
    public record Line(String docNo, String dueDate, String openAmount, long daysOverdue, String interest) {
    }
}
