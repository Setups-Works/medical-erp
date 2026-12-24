package com.setupsworks.marunthagam.modules.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ErrorCsvTest {

    @Test
    void cellsThatStartLikeAFormulaGetASingleQuote() {
        assertThat(ErrorCsv.safe("=1+1")).isEqualTo("'=1+1");
        assertThat(ErrorCsv.safe("+91")).isEqualTo("'+91");
        assertThat(ErrorCsv.safe("-5")).isEqualTo("'-5");
        assertThat(ErrorCsv.safe("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(ErrorCsv.safe("\tx")).isEqualTo("'\tx");
        assertThat(ErrorCsv.safe("Paracetamol")).isEqualTo("Paracetamol");
        assertThat(ErrorCsv.safe("a=b")).isEqualTo("a=b");
        assertThat(ErrorCsv.safe("")).isEmpty();
        assertThat(ErrorCsv.safe(null)).isEmpty();
    }

    @Test
    void buildsHeaderPlusErrorColumnAndQuotesCommas() {
        String csv = ErrorCsv.build(List.of("name", "code"), List.of("Medicine name", "Code"),
                List.of(new ErrorCsv.Line(Map.of("name", "=HYPERLINK(\"x\")", "code", "A,B"), "Code is taken.")));

        assertThat(csv).isEqualTo("Medicine name,Code,error\r\n\"'=HYPERLINK(\"\"x\"\")\",\"A,B\",Code is taken.\r\n");
    }
}
