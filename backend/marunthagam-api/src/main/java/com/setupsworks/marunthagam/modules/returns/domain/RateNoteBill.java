package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The posted invoice a rate note is raised against, sold or bought. */
public interface RateNoteBill {

    UUID getId();

    UUID getBranchId();

    String getDocNo();

    LocalDate getDocDate();

    String getPartyName();

    BigDecimal getGrandTotal();
}
