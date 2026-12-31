package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates;
import com.setupsworks.marunthagam.modules.notification.repository.EmailTemplateStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * {@link EmailTemplates}. Not transactional itself: staff writes join the platform module's transaction, which also
 * holds the permission check and the platform_change row.
 */
@Service
class EmailTemplateService implements EmailTemplates {

    private static final Pattern ADDRESS = Pattern.compile("^[a-z0-9._%+-]+@[a-z0-9-]+(\\.[a-z0-9-]+)+$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    /** Only shown in a preview; .example never resolves. */
    private static final String SAMPLE_LINK = "https://marunthagam.example/link";

    private final EmailTemplateStore store;
    private final Clock clock;

    EmailTemplateService(EmailTemplateStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override
    public List<Template> list() {
        return store.all();
    }

    @Override
    public Template get(String code) {
        return store.find(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "EMAIL_TEMPLATE_NOT_FOUND", "This email doesn't exist."));
    }

    @Override
    public Template save(String code, long version, Draft draft) {
        Draft clean = check(get(code), draft);
        return written(code, store.update(code, version, clean, TenantContext.userId().orElse(null), clock.instant()));
    }

    @Override
    public Template reset(String code, long version) {
        get(code);
        return written(code, store.update(code, version, null, TenantContext.userId().orElse(null), clock.instant()));
    }

    private Template written(String code, boolean done) {
        if (!done) {
            throw conflict();
        }
        return get(code);
    }

    @Override
    public Layout layout() {
        return store.layout();
    }

    @Override
    public Layout saveLayout(long version, String footerText, String supportEmail) {
        String footer = trimmed("footerText", footerText, 3, 500, "Use 3 to 500 characters.");
        String mail = supportEmail == null || supportEmail.isBlank() ? null : supportEmail.strip().toLowerCase(java.util.Locale.ROOT);
        if (mail != null && (mail.length() > 254 || !ADDRESS.matcher(mail).matches())) {
            throw bad("EMAIL_TEMPLATE_INVALID", "Enter a valid email address.", "supportEmail");
        }
        if (!store.updateLayout(version, footer, mail, TenantContext.userId().orElse(null), clock.instant())) {
            throw conflict();
        }
        return store.layout();
    }

    @Override
    public Rendered preview(String code, Draft draft) {
        Template t = get(code);
        Map<String, String> samples = t.variables().stream().collect(Collectors.toMap(Variable::name, Variable::sample));
        return EmailRenderer.render(check(t, draft), samples, t.hasButton() ? SAMPLE_LINK : null, store.layout(), null, "");
    }

    /** The stored wording with real values. */
    Rendered render(String code, Map<String, String> values, String link, String business, String extraFooter) {
        Template t = get(code);
        return EmailRenderer.render(new Draft(t.subject(), t.heading(), t.body(), t.buttonLabel()), values, link,
                store.layout(), business, extraFooter);
    }

    private static Draft check(Template t, Draft d) {
        String subject = oneLine("subject", d.subject(), 3, 200);
        String heading = oneLine("heading", d.heading(), 2, 150);
        String body = trimmed("body", d.body(), 10, 5000, "Use 10 to 5000 characters.").replace("\r\n", "\n");
        String button = t.hasButton() ? oneLine("buttonLabel", d.buttonLabel(), 2, 40) : null;
        Set<String> known = t.variables().stream().map(Variable::name).collect(Collectors.toSet());
        placeholders("subject", subject, known);
        placeholders("heading", heading, known);
        Set<String> inBody = placeholders("body", body, known);
        if (button != null) {
            placeholders("buttonLabel", button, known);
        }
        // Mail apps may cut the subject and heading, so what must reach the reader has to be in the body.
        for (Variable v : t.variables()) {
            if (v.required() && !inBody.contains(v.name())) {
                throw bad("EMAIL_TEMPLATE_VARIABLE_REQUIRED", "Keep {{" + v.name() + "}} in the message: " + v.label() + ".", "body");
            }
        }
        return new Draft(subject, heading, body, button);
    }

    private static Set<String> placeholders(String field, String text, Set<String> known) {
        Set<String> found = new HashSet<>();
        Matcher m = EmailRenderer.PLACEHOLDER.matcher(text);
        while (m.find()) {
            if (!known.contains(m.group(1))) {
                throw bad("EMAIL_TEMPLATE_VARIABLE_UNKNOWN", "This email has no value called {{" + m.group(1) + "}}.", field);
            }
            found.add(m.group(1));
        }
        String rest = m.replaceAll("");
        if (rest.contains("{{") || rest.contains("}}")) {
            throw bad("EMAIL_TEMPLATE_VARIABLE_UNKNOWN", "Write values like {{name}}, with two brackets on each side.", field);
        }
        return found;
    }

    private static String oneLine(String field, String value, int min, int max) {
        String s = trimmed(field, value, min, max, "Use " + min + " to " + max + " characters.");
        if (CONTROL.matcher(s).find()) {
            throw bad("EMAIL_TEMPLATE_INVALID", "Keep this on one line.", field);
        }
        return s;
    }

    private static String trimmed(String field, String value, int min, int max, String message) {
        String s = value == null ? "" : value.strip();
        if (s.length() < min || s.length() > max) {
            throw bad("EMAIL_TEMPLATE_INVALID", message, field);
        }
        return s;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
