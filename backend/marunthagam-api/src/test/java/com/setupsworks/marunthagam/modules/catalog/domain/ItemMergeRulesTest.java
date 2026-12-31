package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemMergeRules.Facts;

import org.junit.jupiter.api.Test;

/** The merge matching rules without a database: manufacturer, dosage form, schedule; unset only matches unset. */
class ItemMergeRulesTest {

    private static final UUID MAKER = UUID.randomUUID();

    @Test
    void identicalFactsMatch() {
        assertThat(ItemMergeRules.differingFields(new Facts(MAKER, "Tablet", "H"), new Facts(MAKER, "Tablet", "H")))
                .isEmpty();
    }

    @Test
    void unsetMatchesUnsetOnly() {
        assertThat(ItemMergeRules.differingFields(new Facts(null, null, null), new Facts(null, " ", null))).isEmpty();
        assertThat(ItemMergeRules.differingFields(new Facts(null, "Tablet", null), new Facts(null, null, null)))
                .containsExactly("dosageForm");
        assertThat(ItemMergeRules.differingFields(new Facts(MAKER, null, null), new Facts(null, null, null)))
                .containsExactly("manufacturer");
        assertThat(ItemMergeRules.differingFields(new Facts(null, null, "H"), new Facts(null, null, null)))
                .containsExactly("schedule");
    }

    @Test
    void dosageFormIgnoresCaseAndExtraSpaces() {
        assertThat(ItemMergeRules.differingFields(new Facts(MAKER, "Oral  Solution", "H"),
                new Facts(MAKER, " oral solution ", "H"))).isEmpty();
    }

    @Test
    void everyDifferingFieldIsNamedInOrder() {
        assertThat(ItemMergeRules.differingFields(new Facts(MAKER, "Tablet", "H"),
                new Facts(UUID.randomUUID(), "Syrup", "G")))
                .containsExactly("manufacturer", "dosageForm", "schedule");
        assertThat(ItemMergeRules.label("dosageForm")).isEqualTo("dosage form");
    }
}
