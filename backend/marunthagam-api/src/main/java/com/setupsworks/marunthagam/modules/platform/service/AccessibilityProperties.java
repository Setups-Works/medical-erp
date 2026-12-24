package com.setupsworks.marunthagam.modules.platform.service;

import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What the public accessibility statement says (PLT-42, {@code /accessibility}). Configuration, so the wording and the
 * dates change without a release and nothing is claimed in code. The honest default is PARTIAL and not audited: a
 * statement may only say FULL or an independent audit once someone has actually done it.
 *
 * @param standard             the standard aimed at, e.g. "WCAG 2.1" (ENTERPRISE_READINESS §9, R-45)
 * @param level                the level aimed at: A, AA or AAA
 * @param conformance          how far the product meets it today
 * @param independentlyAudited true only after an outside audit; the page says so, or says it has not happened
 * @param reviewedOn           when the statement was last reviewed; empty = the page shows no date
 * @param contactEmail         where people report a barrier; empty = the page shows no address
 * @param responseDays         how many days we aim to answer a report in; 0 = no promise is shown
 * @param measures             what is in place today, one sentence each
 * @param limitations          what is known not to meet the standard yet, one sentence each
 */
@ConfigurationProperties("meno.platform.accessibility")
public record AccessibilityProperties(
        @DefaultValue("WCAG 2.1") String standard,
        @DefaultValue("AA") String level,
        @DefaultValue("PARTIAL") Conformance conformance,
        @DefaultValue("false") boolean independentlyAudited,
        LocalDate reviewedOn,
        @DefaultValue("") String contactEmail,
        @DefaultValue("0") int responseDays,
        @DefaultValue List<String> measures,
        @DefaultValue List<String> limitations) {

    public enum Conformance { FULL, PARTIAL, NONE }

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,255}$");
    public static final int MAX_DAYS = 90;
    public static final int MAX_LINE = 400;

    /** A bad value stops start-up with a clear message, so a typo never reaches a public page. */
    public AccessibilityProperties {
        if (standard == null || standard.isBlank() || standard.length() > 40) {
            throw new IllegalArgumentException("meno.platform.accessibility.standard must be 1 to 40 characters");
        }
        if (!List.of("A", "AA", "AAA").contains(level)) {
            throw new IllegalArgumentException("meno.platform.accessibility.level must be A, AA or AAA");
        }
        if (!contactEmail.isBlank() && !EMAIL.matcher(contactEmail.strip()).matches()) {
            throw new IllegalArgumentException("meno.platform.accessibility.contact-email is not an email address");
        }
        if (responseDays < 0 || responseDays > MAX_DAYS) {
            throw new IllegalArgumentException("meno.platform.accessibility.response-days must be 0 to " + MAX_DAYS);
        }
        if (independentlyAudited && conformance == Conformance.NONE) {
            throw new IllegalArgumentException("an audited product cannot have conformance NONE; choose PARTIAL or FULL");
        }
        measures = clean("measures", measures);
        limitations = clean("limitations", limitations);
    }

    private static List<String> clean(String name, List<String> lines) {
        List<String> out = lines.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (out.stream().anyMatch(s -> s.length() > MAX_LINE)) {
            throw new IllegalArgumentException("meno.platform.accessibility." + name + ": keep each line under " + MAX_LINE + " characters");
        }
        return out;
    }
}
