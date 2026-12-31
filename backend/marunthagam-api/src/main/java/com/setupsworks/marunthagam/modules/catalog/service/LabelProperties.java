package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Barcode label printing (INV-15, rule 13: configuration, not code). Builder's choices, Prakalya to confirm: the label
 * sizes on offer, the most labels in one print job, and which fields a label can carry. The screen draws what the API
 * lists; a size or field is added here, not in the page.
 */
@ConfigurationProperties("meno.catalog.labels")
public record LabelProperties(@DefaultValue("200") int maxPerJob, @DefaultValue List<Size> sizes,
        @DefaultValue List<Field> fields) {

    /** A label size in millimetres. */
    public record Size(String code, String label, BigDecimal widthMm, BigDecimal heightMm) {
    }

    /** A field a label can show; {@code defaultOn} says whether the screen ticks it first. */
    public record Field(String code, String label, boolean defaultOn) {
    }

    public LabelProperties {
        if (maxPerJob < 1) {
            throw new IllegalArgumentException("meno.catalog.labels: max-per-job must be positive");
        }
        sizes = List.copyOf(sizes);
        fields = List.copyOf(fields);
        for (Size s : sizes) {
            if (s.code() == null || s.code().isBlank() || s.label() == null || s.widthMm() == null
                    || s.heightMm() == null || s.widthMm().signum() <= 0 || s.heightMm().signum() <= 0) {
                throw new IllegalArgumentException("meno.catalog.labels: every size needs a code, label, width-mm and height-mm above 0");
            }
        }
        for (Field f : fields) {
            if (f.code() == null || f.code().isBlank() || f.label() == null) {
                throw new IllegalArgumentException("meno.catalog.labels: every field needs a code and a label");
            }
        }
    }
}
