package com.setupsworks.meno.modules.compliance.domain;

/** Closed purpose codes prevent free-text patient details from entering the access log. */
public enum PrescriptionAccessPurpose {
    DISPENSING,
    CUSTOMER_REQUEST,
    LEGAL_INSPECTION,
    PHARMACY_AUDIT,
    OTHER
}
