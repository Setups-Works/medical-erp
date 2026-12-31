package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SaltNamesTest {

    @Test
    void readsTheSaltsOutOfAComposition() {
        assertThat(SaltNames.of("Paracetamol (IP) 500 mg + Caffeine 65mg")).containsExactly("paracetamol", "caffeine");
        assertThat(SaltNames.of("Amoxicillin 500 mg+Clavulanic Acid 125 mg")).containsExactly("amoxicillin", "clavulanic acid");
        assertThat(SaltNames.of("Vitamin B12 500 mcg")).containsExactly("vitamin b12");
        assertThat(SaltNames.of("Cotton")).containsExactly("cotton");
        assertThat(SaltNames.of("+ 5 mg")).isEmpty();
        assertThat(SaltNames.of(null)).isEmpty();
    }
}
