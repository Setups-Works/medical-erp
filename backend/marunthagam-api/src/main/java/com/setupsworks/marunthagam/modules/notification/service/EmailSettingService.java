package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.notification.repository.EmailSettingStore;
import com.setupsworks.marunthagam.modules.notification.repository.EmailSettingStore.Setting;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email notifications (NTF-02): whether a business emails at all, under what sender name and reply-to address, and
 * which kinds of email (invoices, reports, alerts) it allows. Nothing is stored until the first save; before that email
 * is off. This service holds the choices and sends a test message; the senders that email invoices, reports and
 * alerts come with those features and read {@link #allows}. Reads need {@code notification.email.view}, writes and the
 * test message {@code notification.email.manage}.
 */
@Service
public class EmailSettingService {

    public static final String VIEW = "notification.email.view";
    public static final String MANAGE = "notification.email.manage";

    /** Mirrors the DB checks and packages/validation/src/emailNotifications.ts. */
    static final int SENDER_NAME_MIN = 2;
    static final int SENDER_NAME_MAX = 60;
    static final int EMAIL_MAX = 254;
    private static final Pattern SENDER_NAME = Pattern.compile("^[^<>\"@,;:\\p{Cntrl}]+$");
    private static final Pattern EMAIL = Pattern.compile("^[a-z0-9._%+-]+@[a-z0-9-]+(\\.[a-z0-9-]+)+$");
    /** One test message per business per this long, so the button cannot be used to flood an inbox. */
    private static final Duration TEST_GAP = Duration.ofSeconds(30);

    /** The kinds of email, as the page and the senders name them. */
    public enum Kind { INVOICES, REPORTS, ALERTS }

    private final EmailSettingStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final EmailSender sender;
    private final Clock clock;
    private final boolean smtpConfigured;
    private final Map<UUID, Instant> lastTest = new ConcurrentHashMap<>();

    EmailSettingService(EmailSettingStore store, PermissionChecker permissions, AuditRecorder audit,
            EmailSender sender, Clock clock, @Value("${spring.mail.host:}") String mailHost) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.sender = sender;
        this.clock = clock;
        this.smtpConfigured = mailHost != null && !mailHost.isBlank();
    }

    /**
     * The settings as the page shows them. {@code version} is 0 until the first save (the ETag).
     * {@code serverConfigured} is false when Marunthagam has no mail server, so the page can say nothing will be delivered.
     */
    @Schema(name = "EmailSettingView")
    public record EmailSettings(boolean enabled, String senderName, String replyTo, boolean invoices, boolean reports,
            boolean alerts, boolean serverConfigured, boolean customised, long version, int senderNameMax,
            int emailMax) {
    }

    @Schema(name = "EmailTestResult")
    public record TestResult(boolean serverConfigured, String sentTo) {
    }

    @Transactional(readOnly = true)
    public EmailSettings get() {
        permissions.require(VIEW);
        return view(store.find(TenantContext.requireTenantId()).orElse(null));
    }

    /** True when {@link #allows} and Marunthagam has a mail server, so the message really goes out (not just a log line). */
    @Transactional(readOnly = true)
    public boolean canSend(Kind kind) {
        return smtpConfigured && allows(kind);
    }

    /** True when this business has switched email on and allows this kind. Read by the senders, no permission check. */
    @Transactional(readOnly = true)
    public boolean allows(Kind kind) {
        Setting s = store.find(TenantContext.requireTenantId()).orElse(null);
        if (s == null || !s.enabled()) {
            return false;
        }
        return switch (kind) {
            case INVOICES -> s.invoices();
            case REPORTS -> s.reports();
            case ALERTS -> s.alerts();
        };
    }

    /**
     * Saves the settings. {@code version} is the ETag the page was shown (0 when never saved). A save equal to what is
     * in force changes nothing (no version, no audit entry).
     */
    @Transactional
    public EmailSettings update(long version, boolean enabled, String senderName, String replyTo, boolean invoices,
            boolean reports, boolean alerts) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String name = checkedName(senderName);
        String reply = checkedEmail(replyTo, "reply-to");
        Setting current = store.find(tenantId).orElse(null);
        if ((current == null ? 0 : current.version()) != version) {
            throw conflict();
        }
        Setting before = current == null ? new Setting(null, false, null, null, true, true, true, 0, null) : current;
        Setting after = new Setting(before.id(), enabled, name, reply, invoices, reports, alerts, before.version(),
                before.updatedAt());
        if (Objects.equals(values(before), values(after))) {
            return view(current);
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        if (current == null) {
            try {
                store.insert(tenantId, after, by, now);
            } catch (DataIntegrityViolationException e) {
                throw conflict(); // two first saves at once: the unique key let only one through
            }
        } else if (!store.update(tenantId, version, after, by, now)) {
            throw conflict();
        }
        Setting saved = store.find(tenantId).orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EMAIL_SETTING, saved.id(),
                "Changed the email notification settings").before(values(before)).after(values(after)));
        return view(saved);
    }

    /**
     * Sends one test message to {@code to}. The message says nothing about the business's data. If Marunthagam has no mail
     * server the message is only logged, and the answer says so ({@code serverConfigured} false). One per business per
     * 30 seconds (429).
     */
    public TestResult sendTest(String to) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String address = checkedEmail(to, "test");
        if (address == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "NOTIFICATION_EMAIL_ADDRESS_INVALID",
                    "Enter an email address.");
        }
        Instant now = clock.instant();
        Instant previous = lastTest.put(tenantId, now);
        if (previous != null && Duration.between(previous, now).compareTo(TEST_GAP) < 0) {
            lastTest.put(tenantId, previous);
            throw new MarunthagamException(HttpStatus.TOO_MANY_REQUESTS, "NOTIFICATION_EMAIL_TEST_TOO_SOON",
                    "A test email was just sent. Wait a few seconds and try again.");
        }
        Setting saved = store.find(tenantId).orElse(null);
        sender.send(new OutgoingEmail(address, "Marunthagam test email",
                "This is a test email from Marunthagam. If you can read it, email notifications can reach you.",
                saved == null ? null : saved.senderName(), saved == null ? null : saved.replyTo())
                .using("TEST_EMAIL", java.util.Map.of()));
        return new TestResult(smtpConfigured, address);
    }

    private static Map<String, Object> values(Setting s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", s.enabled());
        m.put("senderName", s.senderName());
        m.put("replyTo", s.replyTo());
        m.put("invoices", s.invoices());
        m.put("reports", s.reports());
        m.put("alerts", s.alerts());
        return m;
    }

    private EmailSettings view(Setting s) {
        boolean stored = s != null;
        return new EmailSettings(stored && s.enabled(), stored ? s.senderName() : null, stored ? s.replyTo() : null,
                !stored || s.invoices(), !stored || s.reports(), !stored || s.alerts(), smtpConfigured, stored,
                stored ? s.version() : 0, SENDER_NAME_MAX, EMAIL_MAX);
    }

    /** Blank = none. Trimmed; 2 to 60 characters with no &lt; &gt; " @ , ; : or control characters (it goes into the From header). */
    private static String checkedName(String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) {
            return null;
        }
        if (v.length() < SENDER_NAME_MIN || v.length() > SENDER_NAME_MAX || !SENDER_NAME.matcher(v).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "NOTIFICATION_EMAIL_SENDER_NAME_INVALID",
                    "Enter a name of " + SENDER_NAME_MIN + " to " + SENDER_NAME_MAX
                            + " letters or numbers, without < > \" @ , ; :");
        }
        return v;
    }

    /** Blank = none. Trimmed and lower-cased; a plain address of at most 254 characters. */
    private static String checkedEmail(String raw, String what) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return null;
        }
        if (v.length() > EMAIL_MAX || !EMAIL.matcher(v).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "NOTIFICATION_EMAIL_ADDRESS_INVALID",
                    "Enter a valid email address.");
        }
        return v;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
