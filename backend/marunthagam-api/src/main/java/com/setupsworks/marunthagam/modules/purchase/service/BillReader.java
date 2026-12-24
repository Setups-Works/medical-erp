package com.setupsworks.marunthagam.modules.purchase.service;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.setupsworks.marunthagam.modules.purchase.domain.BillTable;
import org.apache.commons.csv.CSVFormat;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

/** A CSV or PDF bill as rows of cells, header first. An empty list means no table could be read. */
@Component
class BillReader {

    private final PurchaseInboxProperties limits;

    BillReader(PurchaseInboxProperties limits) {
        this.limits = limits;
    }

    static boolean isPdf(byte[] bytes) {
        return bytes.length > 4 && "%PDF".equals(new String(bytes, 0, 4, StandardCharsets.US_ASCII));
    }

    List<List<String>> read(byte[] bytes) {
        try {
            return isPdf(bytes) ? pdf(bytes) : csv(bytes);
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    private static List<List<String>> csv(byte[] bytes) throws IOException {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        try (var parser = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(true).setTrim(true).get()
                .parse(new StringReader(text))) {
            List<List<String>> rows = parser.stream().map(r -> r.stream().toList())
                    .filter(r -> r.stream().anyMatch(c -> !c.isBlank())).toList();
            return rows.size() > 1 ? rows : List.of();
        }
    }

    private List<List<String>> pdf(byte[] bytes) throws IOException {
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            List<List<String>> rows = new ArrayList<>();
            for (int page = 1; page <= Math.min(doc.getNumberOfPages(), limits.maxPages()); page++) {
                Collector collector = new Collector();
                collector.setStartPage(page);
                collector.setEndPage(page);
                collector.getText(doc);
                rows.addAll(BillTable.rows(collector.items));
            }
            return BillTable.table(rows);
        }
    }

    private static final class Collector extends PDFTextStripper {

        private final List<BillTable.Text> items = new ArrayList<>();

        private Collector() {
            setSortByPosition(true);
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            if (positions.isEmpty() || text.toLowerCase(Locale.ROOT).isBlank()) {
                return;
            }
            TextPosition first = positions.get(0);
            TextPosition last = positions.get(positions.size() - 1);
            float x = first.getXDirAdj();
            items.add(new BillTable.Text(text, x, first.getYDirAdj(),
                    last.getXDirAdj() + last.getWidthDirAdj() - x));
        }
    }
}
