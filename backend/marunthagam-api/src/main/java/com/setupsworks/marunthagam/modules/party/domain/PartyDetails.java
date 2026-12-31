package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;

/** What a {@link Party} is added with, already checked; null = not given. */
public record PartyDetails(PartyType type, String kind, String code, String name, String printName,
        String registrationType, String gstin, String stateCode, String phone, String rateMode, Integer creditDays,
        BigDecimal creditLimit) {
}
