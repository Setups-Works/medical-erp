package com.setupsworks.marunthagam.modules.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.domain.FileSniffer;
import com.setupsworks.marunthagam.support.Xlsx;

import org.junit.jupiter.api.Test;

/** Content sniffing: what the bytes are decides, never the file name (VALIDATION_AND_BUSINESS_RULES.md §2). */
class FileSnifferTest {

    private static final long LIMIT = 50L * 1024 * 1024;

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void plainCsvIsCsv() {
        assertThat(FileSniffer.sniff(utf8("name,code\r\nParacetamol,P1\r\n"), LIMIT)).contains(FileKind.CSV);
    }

    @Test
    void csvWithByteOrderMarkAndNonLatinTextIsCsv() {
        byte[] body = utf8("name\nपैरासिटामोल\n");
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);
        assertThat(FileSniffer.sniff(withBom, LIMIT)).contains(FileKind.CSV);
    }

    @Test
    void aRealWorkbookIsXlsx() {
        assertThat(FileSniffer.sniff(Xlsx.of(List.of(List.of("name"), List.of("x"))), LIMIT)).contains(FileKind.XLSX);
    }

    @Test
    void anExecutableRenamedCsvIsRefused() {
        byte[] exe = new byte[] { 'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0, (byte) 0xFF, (byte) 0xFF };
        assertThat(FileSniffer.sniff(exe, LIMIT)).isEmpty();
    }

    @Test
    void textWithControlCharactersIsRefused() {
        assertThat(FileSniffer.sniff(utf8("name\u0000,code\n"), LIMIT)).isEmpty();
    }

    @Test
    void invalidUtf8IsRefused() {
        assertThat(FileSniffer.sniff(new byte[] { 'a', ',', (byte) 0xC3, 0x28, '\n' }, LIMIT)).isEmpty();
    }

    @Test
    void emptyOrBlankIsRefused() {
        assertThat(FileSniffer.sniff(new byte[0], LIMIT)).isEmpty();
        assertThat(FileSniffer.sniff(utf8("  \r\n\t"), LIMIT)).isEmpty();
    }

    @Test
    void aZipThatIsNotAWorkbookIsRefused() {
        assertThat(FileSniffer.sniff(Xlsx.plainZip(), LIMIT)).isEmpty();
    }

    @Test
    void aBrokenZipIsRefused() {
        byte[] zip = Xlsx.of(List.of(List.of("a")));
        byte[] cut = java.util.Arrays.copyOf(zip, 40);
        assertThat(FileSniffer.sniff(cut, LIMIT)).isEmpty();
    }

    @Test
    void aWorkbookThatInflatesTooFarIsRefused() {
        byte[] bomb = Xlsx.inflating(8);
        assertThat(bomb.length).isLessThan(100_000);
        assertThat(FileSniffer.sniff(bomb, 4L * 1024 * 1024)).isEmpty();
        assertThat(FileSniffer.sniff(bomb, 16L * 1024 * 1024)).contains(FileKind.XLSX);
    }
}
