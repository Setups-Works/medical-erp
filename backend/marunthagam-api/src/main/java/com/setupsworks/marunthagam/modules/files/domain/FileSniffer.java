package com.setupsworks.marunthagam.modules.files.domain;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.setupsworks.marunthagam.modules.files.api.FileKind;

/**
 * Finds what a file really is from its bytes (VALIDATION_AND_BUSINESS_RULES.md §2: "uploaded files: type sniffing +
 * size"). The file name and the browser's MIME type are never trusted: an {@code .exe} renamed {@code .csv} is
 * refused, and so is a {@code .zip} renamed {@code .xlsx}.
 *
 * <ul>
 * <li>XLSX: a zip file with {@code xl/workbook.xml}. The zip is read through (inflated, not kept) with a cap on the
 * number of entries and on the total inflated size, so a small "zip bomb" is refused instead of eating memory later.</li>
 * <li>CSV: text that is valid UTF-8 (a leading byte order mark is fine, Excel writes one) with no control
 * characters other than tab, line feed and carriage return. Binary files fail this at once.</li>
 * </ul>
 */
public final class FileSniffer {

    /** An .xlsx has a few dozen parts; this is generous and only stops absurd archives. */
    private static final int MAX_ZIP_ENTRIES = 1_000;
    private static final String WORKBOOK_PART = "xl/workbook.xml";

    private FileSniffer() {
    }

    /** The kind of {@code bytes}, or empty when it is neither. {@code maxInflatedBytes} caps an xlsx's expanded size. */
    public static Optional<FileKind> sniff(byte[] bytes, long maxInflatedBytes) {
        if (bytes.length == 0) {
            return Optional.empty();
        }
        Optional<FileKind> document = document(bytes);
        if (document.isPresent()) {
            return document;
        }
        if (looksLikeZip(bytes)) {
            return isXlsx(bytes, maxInflatedBytes) ? Optional.of(FileKind.XLSX) : Optional.empty();
        }
        return isCsv(bytes) ? Optional.of(FileKind.CSV) : Optional.empty();
    }

    /** Scans: PDF, JPEG and PNG, told apart by their first bytes. */
    private static Optional<FileKind> document(byte[] b) {
        if (startsWith(b, '%', 'P', 'D', 'F', '-')) {
            return Optional.of(FileKind.PDF);
        }
        if (startsWith(b, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(FileKind.JPEG);
        }
        return startsWith(b, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n') ? Optional.of(FileKind.PNG) : Optional.empty();
    }

    private static boolean startsWith(byte[] b, int... head) {
        if (b.length < head.length) {
            return false;
        }
        for (int i = 0; i < head.length; i++) {
            if ((b[i] & 0xFF) != head[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean looksLikeZip(byte[] b) {
        return b.length > 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
    }

    private static boolean isXlsx(byte[] bytes, long maxInflatedBytes) {
        boolean workbook = false;
        long inflated = 0;
        int entries = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ZIP_ENTRIES) {
                    return false;
                }
                if (WORKBOOK_PART.equals(entry.getName())) {
                    workbook = true;
                }
                int n;
                while ((n = zip.read(buffer)) > 0) {
                    inflated += n;
                    if (inflated > maxInflatedBytes) {
                        return false;
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return false; // a broken or hostile archive is simply "not an xlsx"
        }
        return workbook;
    }

    private static boolean isCsv(byte[] bytes) {
        int start = hasBom(bytes) ? 3 : 0;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes, start,
                            bytes.length - start)).toString();
        } catch (CharacterCodingException e) {
            return false;
        }
        boolean printable = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\t' || c == '\n' || c == '\r') {
                continue;
            }
            if (Character.isISOControl(c) || c == '￾' || c == '￿') {
                return false;
            }
            printable |= !Character.isWhitespace(c);
        }
        return printable;
    }

    private static boolean hasBom(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF;
    }
}
