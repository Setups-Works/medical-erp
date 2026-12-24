package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;

import com.setupsworks.marunthagam.modules.party.domain.PartyMergeRules;

import org.junit.jupiter.api.Test;

/** The pure rules of Party merge (PTY-31): kinds, same-kind and the GSTIN comparison. */
class PartyMergeRulesTest {

    @Test
    void kindIsOneOfThreeIgnoringCase() {
        assertThat(PartyMergeRules.kind(" supplier ")).isEqualTo("SUPPLIER");
        assertThat(PartyMergeRules.kind("Customer")).isEqualTo("CUSTOMER");
        assertThat(PartyMergeRules.kind("RETAILER")).isEqualTo("RETAILER");
        assertThat(PartyMergeRules.kind("DOCTOR")).isNull();
        assertThat(PartyMergeRules.kind("")).isNull();
        assertThat(PartyMergeRules.kind(null)).isNull();
    }

    @Test
    void onlyTheSameTypeMerges() {
        assertThat(PartyMergeRules.sameKind("SUPPLIER", "SUPPLIER")).isTrue();
        assertThat(PartyMergeRules.sameKind("CUSTOMER", "RETAILER")).isFalse();
        assertThat(PartyMergeRules.sameKind("SUPPLIER", "CUSTOMER")).isFalse();
        assertThat(PartyMergeRules.sameKind(null, null)).isFalse();
    }

    @Test
    void gstinDiffersOnlyWhenBothHaveOneAndTheyDiffer() {
        assertThat(PartyMergeRules.gstinDiffers("27AAAAA0000A1Z5", "29AAAAA0000A1Z0")).isTrue();
        assertThat(PartyMergeRules.gstinDiffers("27AAAAA0000A1Z5", " 27aaaaa0000a1z5 ")).isFalse();
        assertThat(PartyMergeRules.gstinDiffers("27AAAAA0000A1Z5", null)).isFalse();
        assertThat(PartyMergeRules.gstinDiffers(null, "27AAAAA0000A1Z5")).isFalse();
        assertThat(PartyMergeRules.gstinDiffers(" ", "27AAAAA0000A1Z5")).isFalse();
        assertThat(PartyMergeRules.gstinDiffers(null, null)).isFalse();
    }

    @Test
    void valuesDifferTreatsBlankAsNotSetAndIgnoresCaseAndSpacing() {
        assertThat(PartyMergeRules.valuesDiffer(null, " ")).isFalse();
        assertThat(PartyMergeRules.valuesDiffer("Alpha  Pharma", "alpha pharma")).isFalse();
        assertThat(PartyMergeRules.valuesDiffer("Alpha", "Beta")).isTrue();
        assertThat(PartyMergeRules.valuesDiffer("Alpha", null)).isTrue();
    }
}
