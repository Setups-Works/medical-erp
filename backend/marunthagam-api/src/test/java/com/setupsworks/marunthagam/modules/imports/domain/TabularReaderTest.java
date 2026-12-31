package com.setupsworks.marunthagam.modules.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.imports.domain.TabularReader.Table;
import com.setupsworks.marunthagam.support.Xlsx;

import org.junit.jupiter.api.Test;

class TabularReaderTest {

    private static byte[] csv(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void readsCsvWithQuotesBomAndExcelRowNumbers() {
        byte[] bom = { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF };
        byte[] body = csv("name, code\r\n\"Cough, syrup\",C1\r\n\r\n  Tablet ,  \r\n");
        byte[] all = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, all, 0, 3);
        System.arraycopy(body, 0, all, 3, body.length);

        Table t = TabularReader.read(all, FileKind.CSV, 10);

        assertThat(t.header()).containsExactly("name", "code");
        assertThat(t.rows()).hasSize(2);
        assertThat(t.rows().get(0).rowNumber()).isEqualTo(2);
        assertThat(t.rows().get(0).cells()).containsExactly("Cough, syrup", "C1");
        // The empty line 3 is skipped but still counts for the numbering, so row numbers match what Excel shows.
        assertThat(t.rows().get(1).rowNumber()).isEqualTo(4);
        assertThat(t.rows().get(1).cells()).containsExactly("Tablet", "");
        assertThat(t.blankRows()).isEqualTo(1);
    }

    @Test
    void readsXlsxFirstSheetWithNumbers() {
        byte[] x = Xlsx.of(List.of(List.of("Medicine name", "Pack quantity"), List.of("Syrup", "#10"),
                List.of("Tablet", "#2.5")));

        Table t = TabularReader.read(x, FileKind.XLSX, 10);

        assertThat(t.header()).containsExactly("Medicine name", "Pack quantity");
        assertThat(t.rows()).hasSize(2);
        assertThat(t.rows().get(0).rowNumber()).isEqualTo(2);
        assertThat(t.rows().get(0).cells()).containsExactly("Syrup", "10");
        assertThat(t.rows().get(1).cells()).containsExactly("Tablet", "2.5");
    }

    @Test
    void moreRowsThanAllowedStopsTheRead() {
        assertThatThrownBy(() -> TabularReader.read(csv("a\n1\n2\n3\n"), FileKind.CSV, 2))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("IMPORTS_TOO_MANY_ROWS"));
        // Exactly the limit is fine.
        assertThat(TabularReader.read(csv("a\n1\n2\n"), FileKind.CSV, 2).rows()).hasSize(2);
    }

    @Test
    void aFileWithoutAHeaderIsRefused() {
        assertThatThrownBy(() -> TabularReader.read(csv("\n\n,,\n"), FileKind.CSV, 5))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("IMPORTS_FILE_EMPTY"));
    }

    @Test
    void anUnreadableWorkbookIsRefused() {
        assertThatThrownBy(() -> TabularReader.read(Xlsx.plainZip(), FileKind.XLSX, 5))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("IMPORTS_FILE_UNREADABLE"));
    }
}
