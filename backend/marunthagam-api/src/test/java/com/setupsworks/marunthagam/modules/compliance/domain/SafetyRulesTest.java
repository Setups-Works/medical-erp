package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.SafetyRules.Medicine;

import org.junit.jupiter.api.Test;

/** Allergy and repeated-salt matching (CMP-13). Synthetic medicines. */
class SafetyRulesTest {

    private static final Map<String, Set<String>> FAMILIES = Map.of("penicillin", Set.of("amoxicillin"), "nsaid", Set.of("diclofenac"));
    private static final Medicine MOX = medicine("Moxtest 500", "amoxicillin", "clavulanic acid");
    private static final Medicine FEVER = medicine("Feverfix 500", "paracetamol");
    private static final Medicine COLD = medicine("Coldtest", "paracetamol", "caffeine");
    private static final Medicine PAIN = medicine("Paintest", "diclofenac sodium");

    private static Medicine medicine(String name, String... salts) {
        return new Medicine(UUID.randomUUID(), name, List.of(salts));
    }

    private static List<Medicine> match(String note) {
        return SafetyRules.allergic(note, List.of(MOX, FEVER, PAIN), FAMILIES);
    }

    @Test
    void anAllergyMatchesByFamilySaltAndBrand() {
        assertThat(match("Rash with Penicillins in 2019")).containsExactly(MOX);
        assertThat(match("PARACETAMOL")).containsExactly(FEVER);
        assertThat(match("feverfix gave hives")).containsExactly(FEVER);
        assertThat(match("NSAIDs")).containsExactly(PAIN);
    }

    @Test
    void nothingMatchesAnEmptyOrUnrelatedNote() {
        assertThat(match(null)).isEmpty();
        assertThat(match("  ")).isEmpty();
        assertThat(match("dust and pollen")).isEmpty();
    }

    @Test
    void aSaltInTwoMedicinesIsRepeated() {
        assertThat(SafetyRules.repeated(List.of(FEVER, COLD, MOX))).containsOnly(Map.entry("paracetamol", List.of(FEVER, COLD)));
        assertThat(SafetyRules.repeated(List.of(FEVER, MOX))).isEmpty();
    }
}
