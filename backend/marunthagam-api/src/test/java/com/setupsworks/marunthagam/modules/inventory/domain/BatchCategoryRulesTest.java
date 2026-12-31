package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/** Batch category text rules: tidy values, the code pattern and the "same name" key. */
class BatchCategoryRulesTest {

    @Test
    void codeIsTrimmedAndUpperCased() {
        assertThat(BatchCategoryRules.code("  cold-chain ")).isEqualTo("COLD-CHAIN");
    }

    @Test
    void nameIsTidiedAndBlankDescriptionIsNone() {
        assertThat(BatchCategoryRules.tidy("  Cold   chain ")).isEqualTo("Cold chain");
        assertThat(BatchCategoryRules.description("   ")).isNull();
        assertThat(BatchCategoryRules.description(null)).isNull();
        assertThat(BatchCategoryRules.description(" Keep  at 2 to 8 ")).isEqualTo("Keep at 2 to 8");
    }

    @Test
    void sameNameIgnoresCaseAndSpaces() {
        assertThat(BatchCategoryRules.nameKey("Cold chain")).isEqualTo(BatchCategoryRules.nameKey("COLDCHAIN"));
        assertThat(BatchCategoryRules.nameKey("High value")).isNotEqualTo(BatchCategoryRules.nameKey("High values"));
    }

    @Test
    void codePatternAcceptsLettersDigitsHyphenUnderscoreSlashOnly() {
        Pattern p = Pattern.compile(BatchCategoryRules.CODE_PATTERN);
        assertThat(p.matcher(" cold_chain-1/a ").matches()).isTrue();
        assertThat(p.matcher("A".repeat(30)).matches()).isTrue();
        assertThat(p.matcher("A".repeat(31)).matches()).isFalse();
        assertThat(p.matcher("a b").matches()).isFalse();
        assertThat(p.matcher("").matches()).isFalse();
        assertThat(p.matcher("a.b").matches()).isFalse();
    }
}
