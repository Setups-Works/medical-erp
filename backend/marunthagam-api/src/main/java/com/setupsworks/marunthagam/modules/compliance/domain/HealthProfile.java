package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.LocalDate;

/** What is sealed in the patient vault for one customer, all of it optional. {@code toString} never shows the values. */
public record HealthProfile(String gender, Integer birthYear, LocalDate birthDate, String allergies,
        String chronicConditions, String regularDoctor, String abhaNumber) {

    public static final HealthProfile NOTHING = new HealthProfile(null, null, null, null, null, null, null);

    public boolean empty() {
        return equals(NOTHING);
    }

    @Override
    public String toString() {
        return "HealthProfile";
    }
}
