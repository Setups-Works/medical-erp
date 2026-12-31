package com.setupsworks.marunthagam.modules.catalog.domain;

/**
 * Everything a person can change on a {@link Manufacturer}, already trimmed (blank = null), the GSTIN upper-case and the
 * email lower-case. {@code manufacturer} / {@code marketer}: makes medicines, sells them, or both.
 */
public record CompanyDetails(String name, boolean manufacturer, boolean marketer, String gstin, String contactPerson,
        String phone, String email, String address, boolean active) {
}
