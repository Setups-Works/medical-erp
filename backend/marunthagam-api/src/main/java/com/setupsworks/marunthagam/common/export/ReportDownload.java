package com.setupsworks.marunthagam.common.export;

import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

/**
 * Web helpers shared by every report download: the response {@link Sink} and the content negotiation that lets a list
 * endpoint answer {@code Accept: text/csv} with the whole filtered report instead of one JSON page (API_GUIDELINES).
 */
public final class ReportDownload {

    /** The one non-JSON representation a list endpoint offers. Excel (xlsx) is not built: that Accept gets a 406. */
    public static final String CSV = "text/csv";

    private ReportDownload() {
    }

    /** Headers are set only when the exporter opens the sink, i.e. after every check passed. */
    public static Sink sink(HttpServletResponse response) {
        return (filename, contentType) -> {
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return response.getOutputStream();
        };
    }

    /**
     * True when the caller prefers CSV: the best-ranked acceptable type (by quality, then order) is
     * {@code text/csv}. No header, {@code *}{@code /*} or JSON first stays JSON, so existing clients are unaffected.
     */
    public static boolean wantsCsv(HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        if (accept == null || accept.isBlank()) {
            return false;
        }
        try {
            // The highest quality wins; on a tie the one listed first (stream max keeps the earlier of equals).
            MediaType best = null;
            for (MediaType t : MediaType.parseMediaTypes(accept)) {
                if (best == null || t.getQualityValue() > best.getQualityValue()) {
                    best = t;
                }
            }
            return best != null && !best.isWildcardType() && !best.isWildcardSubtype()
                    && best.isCompatibleWith(MediaType.parseMediaType(CSV));
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }
}
