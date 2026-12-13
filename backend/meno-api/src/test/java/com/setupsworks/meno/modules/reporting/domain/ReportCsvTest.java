package com.setupsworks.meno.modules.reporting.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The CSV rules every report export relies on: BOM, quoting, CRLF, formula-injection safety. */
class ReportCsvTest {

    private static String write(List<String> header, List<String>... rows) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ReportCsv csv = new ReportCsv(out, header)) {
            for (List<String> r : rows) {
                csv.row(r);
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    @SuppressWarnings("unchecked")
    void writesBomHeaderQuotingAndCrlf() throws Exception {
        String csv = write(List.of("Name", "Amount"), List.of("Alpha, Co \"X\"", "1050.0000"),
                Arrays.asList("Line\nbreak", null));
        assertThat(csv).isEqualTo("﻿Name,Amount\r\n\"Alpha, Co \"\"X\"\"\",1050.0000\r\n\"Line\nbreak\",\r\n");
    }

    @Test
    void neutralisesFormulaCellsButNotNumbers() {
        assertThat(ReportCsv.safe("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(ReportCsv.safe("+91 98765")).isEqualTo("'+91 98765");
        assertThat(ReportCsv.safe("-cmd")).isEqualTo("'-cmd");
        assertThat(ReportCsv.safe("@x")).isEqualTo("'@x");
        assertThat(ReportCsv.safe("\tx")).isEqualTo("'\tx");
        assertThat(ReportCsv.safe("-12.5000")).isEqualTo("-12.5000");
        assertThat(ReportCsv.safe("1050.0000")).isEqualTo("1050.0000");
        assertThat(ReportCsv.safe(null)).isEmpty();
        assertThat(ReportCsv.safe("")).isEmpty();
    }
}
