package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import com.setupsworks.marunthagam.modules.catalog.domain.CompositionText.Part;

import org.junit.jupiter.api.Test;

class CompositionTextTest {

    private static final Map<String, String> UNITS = Map.of("mg", "MG", "iu", "IU", "mg/ml", "MG_ML", "%", "PCT");

    @Test
    void readsSaltsWithTheirStrengths() {
        assertThat(CompositionText.parse("Aceclofenac (100mg) +  Paracetamol (325 mg)", UNITS)).containsExactly(
                new Part("Aceclofenac", new BigDecimal("100"), "MG"),
                new Part("Paracetamol", new BigDecimal("325"), "MG"));
        assertThat(CompositionText.parse("Drug (2.5mg/ml)", UNITS))
                .containsExactly(new Part("Drug", new BigDecimal("2.5"), "MG_ML"));
    }

    @Test
    void neverGuessesAStrength() {
        assertThat(CompositionText.parse("A (10mg/5ml) + B (1% w/w) + C (NA) + D (0mg) + E", UNITS)).containsExactly(
                new Part("A", null, null), new Part("B", null, null), new Part("C", null, null),
                new Part("D", null, null), new Part("E", null, null));
    }

    @Test
    void keepsBracketsThatBelongToTheName() {
        assertThat(CompositionText.parse("Vitamin B12 (A + B) (5mg)", UNITS))
                .containsExactly(new Part("Vitamin B12 (A + B)", new BigDecimal("5"), "MG"));
        assertThat(CompositionText.parse(null, UNITS)).isEmpty();
        assertThat(CompositionText.parse(" + ", UNITS)).isEmpty();
    }
}
