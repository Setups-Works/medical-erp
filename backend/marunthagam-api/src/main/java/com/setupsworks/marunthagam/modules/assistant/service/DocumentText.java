package com.setupsworks.marunthagam.modules.assistant.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/** AIA-12: the text of an upload page by page, and the pieces it is searched in. The kind is read from the bytes, not the name. */
public final class DocumentText {

    /** One searchable piece and the page it came from. */
    public record Piece(int page, String text) {
    }

    /** The file can't be used; the message is for the person. */
    public static class Unreadable extends RuntimeException {

        Unreadable(String message) {
            super(message);
        }
    }

    private DocumentText() {
    }

    /** A PDF's pages, or a plain UTF-8 text file as one page. */
    public static List<String> pages(byte[] bytes, int maxPages) {
        if (bytes.length > 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F') {
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                if (pdf.getNumberOfPages() > maxPages) {
                    throw new Unreadable("The file has more than " + maxPages + " pages. Upload it in parts.");
                }
                List<String> pages = new ArrayList<>();
                PDFTextStripper stripper = new PDFTextStripper();
                for (int p = 1; p <= pdf.getNumberOfPages(); p++) {
                    stripper.setStartPage(p);
                    stripper.setEndPage(p);
                    pages.add(stripper.getText(pdf));
                }
                return pages;
            } catch (IOException e) {
                throw new Unreadable("We couldn't read that PDF. It may be damaged or password protected.");
            }
        }
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.indexOf('\0') >= 0) {
                throw new Unreadable("Upload a PDF or a plain text file.");
            }
            return List.of(text);
        } catch (CharacterCodingException e) {
            throw new Unreadable("Upload a PDF or a plain text file.");
        }
    }

    /** Pieces of about {@code size} characters, cut at a space, each repeating the last {@code overlap} of the one before. */
    public static List<Piece> pieces(List<String> pages, int size, int overlap) {
        List<Piece> out = new ArrayList<>();
        for (int p = 0; p < pages.size(); p++) {
            String text = pages.get(p).replaceAll("\\s+", " ").trim();
            int from = 0;
            while (from < text.length()) {
                int to = Math.min(text.length(), from + size);
                if (to < text.length()) {
                    int space = text.lastIndexOf(' ', to);
                    if (space > from + size / 2) {
                        to = space;
                    }
                }
                out.add(new Piece(p + 1, text.substring(from, to).trim()));
                if (to >= text.length()) {
                    break;
                }
                from = Math.max(to - overlap, from + 1);
            }
        }
        return out;
    }
}
