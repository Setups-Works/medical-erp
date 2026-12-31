package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.LocalDate;
import java.util.UUID;

/** The number a credit or debit note was given: branch and financial year, next in the series. */
public record NoteNumber(UUID fyId, String docNo, LocalDate docDate) {
}
