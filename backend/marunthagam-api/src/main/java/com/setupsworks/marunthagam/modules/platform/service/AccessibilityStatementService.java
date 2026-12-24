package com.setupsworks.marunthagam.modules.platform.service;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.platform.service.AccessibilityProperties.Conformance;

import org.springframework.stereotype.Service;

/** The public accessibility statement (PLT-42). Read only; the text lives in {@link AccessibilityProperties}. */
@Service
public class AccessibilityStatementService {

    /** What the page shows. Empty contact, date and days mean "not set", never a made-up value. */
    public record Statement(String standard, String level, Conformance conformance, boolean independentlyAudited,
            LocalDate reviewedOn, String contactEmail, Integer responseDays, List<String> measures,
            List<String> limitations) {
    }

    private final AccessibilityProperties properties;

    AccessibilityStatementService(AccessibilityProperties properties) {
        this.properties = properties;
    }

    public Statement statement() {
        var p = properties;
        return new Statement(p.standard(), p.level(), p.conformance(), p.independentlyAudited(), p.reviewedOn(),
                p.contactEmail().isBlank() ? null : p.contactEmail().strip(),
                p.responseDays() > 0 ? p.responseDays() : null, p.measures(), p.limitations());
    }
}
