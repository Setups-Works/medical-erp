package com.setupsworks.marunthagam.modules.platform.service;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The responsible-disclosure policy (SEC-16): what {@code /.well-known/security.txt} and {@code /security/disclosure}
 * say. Configuration, so the wording and the response times change without a release. Rules: RFC 9116 (Contact and
 * Expires are required, Expires should be under a year away; recorded in RESEARCHED_ANSWERS.md R-48). The safe-harbour
 * paragraph is a legal promise, so it is shown only when {@code safeHarbourEnabled} is set after the business agrees
 * to it (confidence C: ships off).
 *
 * @param contact             where reports go (an email address); empty = no security.txt is served
 * @param baseUrl             the public https address of the web app, no trailing slash; empty = no security.txt
 * @param validityDays        how many days ahead the Expires line of security.txt is set (it moves with the clock)
 * @param acknowledgeDays     we aim to acknowledge a report within this many days
 * @param triageDays          we aim to confirm or reject a report within this many days
 * @param languages           Preferred-Languages line, e.g. "en"
 * @param encryptionUrl       https address of a public key for encrypted reports; empty = no Encryption line
 * @param safeHarbourEnabled  show the safe-harbour paragraph
 * @param scope               what may be tested
 * @param outOfScope          what may not
 * @param howToReport         what a report should contain
 * @param safeHarbour         the safe-harbour paragraph, one line each
 */
@ConfigurationProperties("meno.platform.disclosure")
public record DisclosureProperties(
        @DefaultValue("") String contact,
        @DefaultValue("") String baseUrl,
        @DefaultValue("180") int validityDays,
        @DefaultValue("3") int acknowledgeDays,
        @DefaultValue("7") int triageDays,
        @DefaultValue("en") String languages,
        @DefaultValue("") String encryptionUrl,
        @DefaultValue("false") boolean safeHarbourEnabled,
        @DefaultValue List<String> scope,
        @DefaultValue List<String> outOfScope,
        @DefaultValue List<String> howToReport,
        @DefaultValue List<String> safeHarbour) {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,255}$");
    private static final Pattern HTTPS = Pattern.compile("^https://[^\\s]{3,190}$");
    private static final Pattern LANGUAGES = Pattern.compile("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*(, ?[a-z]{2,3}(-[A-Za-z0-9]{2,8})*)*$");
    public static final int MAX_LINE = 500;

    /** A bad value stops start-up with a clear message, so a typo never reaches a public file. */
    public DisclosureProperties {
        contact = contact.strip();
        baseUrl = baseUrl.strip().replaceAll("/+$", "");
        encryptionUrl = encryptionUrl.strip();
        if (!contact.isEmpty() && !EMAIL.matcher(contact).matches()) {
            throw new IllegalArgumentException("meno.platform.disclosure.contact is not an email address");
        }
        if (!baseUrl.isEmpty() && !HTTPS.matcher(baseUrl).matches()) {
            throw new IllegalArgumentException("meno.platform.disclosure.base-url must be an https address");
        }
        if (!encryptionUrl.isEmpty() && !HTTPS.matcher(encryptionUrl).matches()) {
            throw new IllegalArgumentException("meno.platform.disclosure.encryption-url must be an https address");
        }
        if (validityDays < 30 || validityDays > 365) {
            throw new IllegalArgumentException("meno.platform.disclosure.validity-days must be 30 to 365 (RFC 9116: under a year)");
        }
        if (acknowledgeDays < 1 || acknowledgeDays > 30 || triageDays < acknowledgeDays || triageDays > 60) {
            throw new IllegalArgumentException("meno.platform.disclosure: acknowledge-days 1 to 30, triage-days from there to 60");
        }
        if (!LANGUAGES.matcher(languages.strip()).matches()) {
            throw new IllegalArgumentException("meno.platform.disclosure.languages must be language tags like \"en, ta\"");
        }
        languages = languages.strip();
        scope = clean("scope", scope);
        outOfScope = clean("out-of-scope", outOfScope);
        howToReport = clean("how-to-report", howToReport);
        safeHarbour = clean("safe-harbour", safeHarbour);
    }

    private static List<String> clean(String name, List<String> lines) {
        List<String> out = lines.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (out.stream().anyMatch(s -> s.length() > MAX_LINE)) {
            throw new IllegalArgumentException("meno.platform.disclosure." + name + ": keep each line under " + MAX_LINE + " characters");
        }
        return out;
    }
}
