package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The export file format: BOM, RFC 4180 quoting, and formula neutralising. */
class MedicineCsvTest {

    private static byte[] write(List<String> header, List<List<String>> rows) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MedicineCsv csv = new MedicineCsv(out, header)) {
            for (List<String> row : rows) {
                csv.row(row);
            }
        }
        return out.toByteArray();
    }

    @Test
    void startsWithAUtf8ByteOrderMarkThenTheHeaderAndCrlfLines() throws IOException {
        byte[] bytes = write(List.of("Medicine name", "Code"), List.of(List.of("Paracip 650", "P1")));

        assertThat(Arrays.copyOf(bytes, 3)).containsExactly((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        assertThat(new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8))
                .isEqualTo("Medicine name,Code\r\nParacip 650,P1\r\n");
    }

    @Test
    void quotesCommasQuotesAndLineBreaksAndKeepsNonAsciiText() throws IOException {
        byte[] bytes = write(List.of("A"), List.of(List.of("a,b"), List.of("say \"hi\""), List.of("two\nlines"),
                List.of("Crocin 500 µg क")));

        String text = new String(bytes, StandardCharsets.UTF_8).substring(1);
        assertThat(text).isEqualTo("A\r\n\"a,b\"\r\n\"say \"\"hi\"\"\"\r\n\"two\nlines\"\r\nCrocin 500 µg क\r\n");
    }

    @Test
    void nullIsAnEmptyCell() throws IOException {
        byte[] bytes = write(List.of("A", "B"), List.of(Arrays.asList("x", null)));

        assertThat(new String(bytes, StandardCharsets.UTF_8).substring(1)).isEqualTo("A,B\r\nx,\r\n");
    }

    @Test
    void aCellThatCouldRunAsAFormulaGetsALeadingApostrophe() {
        for (String start : new String[] { "=", "+", "-", "@", "\t", "\r" }) {
            assertThat(MedicineCsv.safe(start + "1+1")).isEqualTo("'" + start + "1+1");
        }
        assertThat(MedicineCsv.safe("Paracetamol = 500")).isEqualTo("Paracetamol = 500");
        assertThat(MedicineCsv.safe("")).isEmpty();
        assertThat(MedicineCsv.safe(null)).isEmpty();
    }

    @Test
    void theApostropheIsAppliedBeforeQuoting() throws IOException {
        byte[] bytes = write(List.of("A"), List.of(List.of("=HYPERLINK(\"x\",\"y\")")));

        assertThat(new String(bytes, StandardCharsets.UTF_8).substring(1))
                .isEqualTo("A\r\n\"'=HYPERLINK(\"\"x\"\",\"\"y\"\")\"\r\n");
    }
}
