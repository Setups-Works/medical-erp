package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;

/** The bundle field rules without Spring or a database. */
class BundleRulesTest {

    @Test
    void quantityIsAboveZeroBelowAHundredThousandWithUpToFourDecimals() {
        assertThat(BundleRules.qty("2", "q")).isEqualByComparingTo("2");
        assertThat(BundleRules.qty(" 0.5 ", "q")).isEqualByComparingTo("0.5");
        assertThat(BundleRules.qty("99999.9999", "q").scale()).isEqualTo(4);
        for (String bad : new String[] { null, "", "0", "0.0000", "-1", "1.00001", "100000", "1,5", "1e2", "abc", "01" }) {
            assertThatThrownBy(() -> BundleRules.qty(bad, "components[3].qty")).as(String.valueOf(bad))
                    .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                        assertThat(e.code()).isEqualTo("CATALOG_BUNDLE_QTY_INVALID");
                        assertThat(e.properties()).containsEntry("field", "components[3].qty");
                    });
        }
    }

    @Test
    void quantityTextHasNoTrailingZerosAndNoExponent() {
        assertThat(BundleRules.qtyText(new BigDecimal("2.0000"))).isEqualTo("2");
        assertThat(BundleRules.qtyText(new BigDecimal("1.2500"))).isEqualTo("1.25");
        assertThat(BundleRules.qtyText(new BigDecimal("10.0000"))).isEqualTo("10");
        assertThat(BundleRules.qtyText(new BigDecimal("0.0500"))).isEqualTo("0.05");
    }

    @Test
    void tidyTrimsCollapsesAndTurnsEmptyIntoNull() {
        assertThat(BundleRules.tidy("  Dressing   kit ")).isEqualTo("Dressing kit");
        assertThat(BundleRules.tidy("   ")).isNull();
        assertThat(BundleRules.tidy(null)).isNull();
    }

    @Test
    void codeAndBarcodePatterns() {
        Pattern code = Pattern.compile(BundleRules.CODE_PATTERN);
        assertThat(code.matcher("KIT-01/A").matches()).isTrue();
        assertThat(code.matcher("K".repeat(30)).matches()).isTrue();
        assertThat(code.matcher("K".repeat(31)).matches()).isFalse();
        assertThat(code.matcher("KIT 01").matches()).isFalse();
        Pattern barcode = Pattern.compile(BundleRules.BARCODE_PATTERN);
        assertThat(barcode.matcher("ab1").matches()).isTrue();
        assertThat(barcode.matcher("ab").matches()).isFalse();
        assertThat(barcode.matcher("1".repeat(48)).matches()).isTrue();
        assertThat(barcode.matcher("1".repeat(49)).matches()).isFalse();
    }
}
