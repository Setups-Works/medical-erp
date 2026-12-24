package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.repository.SmsStore;
import com.setupsworks.marunthagam.modules.notification.repository.SmsStore.Setting;
import com.setupsworks.marunthagam.modules.notification.repository.SmsStore.Template;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * SMS integration (NTF-04, /admin/integrations/sms): the business's DLT registration (sender header, principal entity id), its registered templates (one live template per purpose, each with its
 * DLT template id, category and text with {#var#} placeholders), the on / off switch, a test send and the recent results with the last error. Needs notification.sms.view; changing needs
 * notification.sms.manage. Switching on needs a header, an entity id and a live template. The transport itself (the provider account and key) is deployment configuration; until Marunthagam has one the
 * page says so and nothing is faked. Formats and limits are configuration ({@code meno.sms.dlt}); builder's reading of the TRAI DLT rules, RESEARCHED_ANSWERS.md.
 */
@Service
public class SmsIntegrationService {

    @Schema(name = "SmsOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "SmsSettingView")
    public record SettingView(boolean enabled, String senderId, String entityId, Instant lastSentAt, String lastStatus, String lastError, long version) {
    }

    @Schema(name = "SmsTemplateView")
    public record TemplateView(UUID id, String purpose, String purposeLabel, String name, String dltTemplateId, String category, String categoryLabel, String body, int variables, boolean active, long version) {
    }

    @Schema(name = "SmsLogView")
    public record LogView(UUID id, String purpose, String sentTo, String status, String error, Instant createdAt) {
    }

    @Schema(name = "SmsIntegration")
    public record Overview(boolean transportAvailable, SettingView setting, List<TemplateView> templates, List<LogView> recent, List<Option> purposes, List<Option> categories, int variableMax, int bodyMax) {
    }

    @Schema(name = "SmsTestResult")
    public record TestResult(String status, String error) {
    }

    static final String VIEW = "notification.sms.view";
    static final String MANAGE = "notification.sms.manage";
    private static final Pattern SENDER = Pattern.compile("^[A-Z]{3,11}$");
    private static final Pattern DIGITS = Pattern.compile("^[0-9]{10,25}$");
    private static final Pattern MOBILE = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final SmsStore store;
    private final SmsSender transport;
    private final TenantSms tenantSms;
    private final SmsProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Map<UUID, Instant> lastTest = new ConcurrentHashMap<>();

    SmsIntegrationService(SmsStore store, SmsSender transport, TenantSms tenantSms, SmsProperties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.transport = transport;
        this.tenantSms = tenantSms;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Setting s = store.setting(tenantId).orElse(null);
        SettingView setting = s == null ? new SettingView(false, null, null, null, null, null, 0) : new SettingView(s.enabled(), s.senderId(), s.entityId(), s.lastSentAt(), s.lastStatus(), s.lastError(), s.version());
        return new Overview(transport.enabled(), setting, store.templates(tenantId).stream().map(this::view).toList(),
                store.recent(tenantId, properties.dlt().logSize()).stream().map(r -> new LogView(r.id(), r.purpose(), r.sentTo(), r.status(), r.error(), r.createdAt())).toList(), options("sms_purpose"), options("sms_category"),
                properties.dlt().variableMax(), properties.dlt().bodyMax());
    }

    @Transactional
    public SettingView saveSetting(long version, boolean enabled, String senderText, String entityText) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String sender = senderText == null || senderText.isBlank() ? null : senderText.strip().toUpperCase(Locale.ROOT);
        String entity = entityText == null || entityText.isBlank() ? null : entityText.strip();
        if (sender != null && !SENDER.matcher(sender).matches()) {
            throw bad("SMS_SENDER_INVALID", "The sender header is 3 to 11 capital letters, as registered on DLT.", "senderId");
        }
        if (entity != null && !DIGITS.matcher(entity).matches()) {
            throw bad("SMS_ENTITY_INVALID", "The entity id is 10 to 25 digits, as shown on your DLT portal.", "entityId");
        }
        if (enabled && (sender == null || entity == null)) {
            throw bad("SMS_SETUP_INCOMPLETE", "Enter the sender header and the entity id before switching SMS on.", "enabled");
        }
        if (enabled && store.templates(tenantId).stream().noneMatch(Template::active)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SMS_NO_TEMPLATE", "Register at least one template before switching SMS on.");
        }
        Setting current = store.setting(tenantId).orElse(null);
        if ((current == null ? 0 : current.version()) != version) {
            throw conflict();
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        Map<String, Object> before = values(current == null ? null : current.enabled(), current == null ? null : current.senderId(), current == null ? null : current.entityId());
        Map<String, Object> after = values(enabled, sender, entity);
        if (before.equals(after) && current != null) {
            return overviewSetting(current);
        }
        if (current == null) {
            try {
                store.insertSetting(tenantId, enabled, sender, entity, by, now);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw conflict();
            }
        } else if (!store.updateSetting(tenantId, version, enabled, sender, entity, by, now)) {
            throw conflict();
        }
        Setting saved = store.setting(tenantId).orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SMS_SETTING, saved.id(), (enabled ? "Switched SMS on" : "Saved the SMS settings (off)")).before(before).after(after));
        return overviewSetting(saved);
    }

    @Transactional
    public TemplateView saveTemplate(UUID id, Long version, String purposeText, String nameText, String dltText, String categoryText, String bodyText, boolean active) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String purpose = purposeText == null ? "" : purposeText.strip();
        if (!has("sms_purpose", purpose)) {
            throw bad("SMS_PURPOSE_INVALID", "Choose what the message is for.", "purpose");
        }
        String category = categoryText == null ? "" : categoryText.strip();
        if (!has("sms_category", category)) {
            throw bad("SMS_CATEGORY_INVALID", "Choose the DLT category the template was approved under.", "category");
        }
        String name = nameText == null ? "" : nameText.strip().replaceAll("\\s+", " ");
        if (name.length() < 2 || name.length() > 60 || CONTROL.matcher(name).find()) {
            throw bad("SMS_NAME_INVALID", "Give the template a name of 2 to 60 characters.", "name");
        }
        String dlt = dltText == null ? "" : dltText.strip();
        if (!DIGITS.matcher(dlt).matches()) {
            throw bad("SMS_TEMPLATE_ID_INVALID", "The DLT template id is 10 to 25 digits, as shown on your DLT portal.", "dltTemplateId");
        }
        String body = bodyText == null ? "" : bodyText.strip();
        if (body.length() < 5 || body.length() > properties.dlt().bodyMax() || CONTROL.matcher(body).find()) {
            throw bad("SMS_BODY_INVALID", "Paste the approved text exactly, up to " + properties.dlt().bodyMax() + " characters, one line, with {#var#} where a value goes.", "body");
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        if (id == null) {
            UUID newId = Uuids.v7();
            if (!store.insertTemplate(tenantId, newId, purpose, name, dlt, category, body, active, by, now)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "SMS_TEMPLATE_DUPLICATE", "That DLT template id is already registered, or this purpose already has a live template. Switch the other one off first.");
            }
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SMS_TEMPLATE, newId, "Registered the SMS template " + name).after(Map.of("purpose", purpose, "dltTemplateId", dlt, "active", active)));
            return view(store.template(tenantId, newId, false).orElseThrow());
        }
        Template current = store.template(tenantId, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SMS_TEMPLATE_NOT_FOUND", "This template doesn't exist."));
        if (version == null || version != current.version()) {
            throw conflict();
        }
        if (!active && current.active() && store.setting(tenantId).map(Setting::enabled).orElse(false) && store.templates(tenantId).stream().filter(Template::active).count() == 1) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SMS_LAST_TEMPLATE", "This is the only live template. Switch SMS off first, or register another.");
        }
        if (!store.updateTemplate(tenantId, id, version, purpose, name, dlt, category, body, active, by, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SMS_TEMPLATE_DUPLICATE", "That DLT template id is already registered, or this purpose already has a live template. Switch the other one off first.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SMS_TEMPLATE, id, "Changed the SMS template " + name).before(Map.of("purpose", current.purpose(), "dltTemplateId", current.dltTemplateId(), "active", current.active()))
                .after(Map.of("purpose", purpose, "dltTemplateId", dlt, "active", active)));
        return view(store.template(tenantId, id, false).orElseThrow());
    }

    /** Sends a template, with a sample word in each variable, to the given mobile. One per business per {@code meno.sms.dlt.test-gap-seconds}. */
    public TestResult sendTest(UUID templateId, String mobile) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String to = mobile == null ? "" : mobile.strip();
        if (!MOBILE.matcher(to).matches()) {
            throw bad("SMS_MOBILE_INVALID", "Enter a 10-digit mobile number.", "to");
        }
        Template t = templateId == null ? null : store.template(tenantId, templateId, false).orElse(null);
        if (t == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SMS_TEMPLATE_NOT_FOUND", "This template doesn't exist.");
        }
        if (!t.active()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SMS_TEMPLATE_OFF", "Switch the template on to test it.");
        }
        if (!transport.enabled()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SMS_NO_TRANSPORT", "Marunthagam has no SMS provider connected yet, so nothing can be sent.");
        }
        Instant now = clock.instant();
        Instant previous = lastTest.put(tenantId, now);
        if (previous != null && Duration.between(previous, now).getSeconds() < properties.dlt().testGapSeconds()) {
            lastTest.put(tenantId, previous);
            throw new MarunthagamException(HttpStatus.TOO_MANY_REQUESTS, "SMS_TEST_TOO_SOON", "A test was just sent. Wait a few seconds and try again.");
        }
        int slots = variables(t.body());
        List<String> samples = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            samples.add("Sample");
        }
        var result = tenantSms.send(t.purpose(), "+91" + to, samples);
        audit.record(AuditEvent.of(AuditAction.SEND, AuditEntity.SMS_SETTING, null, "Sent a test SMS (" + t.name() + ")").after(Map.of("status", result.status())));
        return new TestResult(result.status(), result.error());
    }

    private SettingView overviewSetting(Setting s) {
        return new SettingView(s.enabled(), s.senderId(), s.entityId(), s.lastSentAt(), s.lastStatus(), s.lastError(), s.version());
    }

    private TemplateView view(Template t) {
        return new TemplateView(t.id(), t.purpose(), label("sms_purpose", t.purpose()), t.name(), t.dltTemplateId(), t.category(), label("sms_category", t.category()), t.body(), variables(t.body()), t.active(), t.version());
    }

    static int variables(String body) {
        return (body.length() - body.replace(TenantSmsService.PLACEHOLDER, "").length()) / TenantSmsService.PLACEHOLDER.length();
    }

    private List<Option> options(String list) {
        return store.options(list).stream().map(o -> new Option(o.code(), o.label())).toList();
    }

    private boolean has(String list, String code) {
        return store.options(list).stream().anyMatch(o -> o.code().equals(code));
    }

    private String label(String list, String code) {
        return store.options(list).stream().filter(o -> o.code().equals(code)).map(SmsStore.OptionRow::label).findFirst().orElse(code);
    }

    private static Map<String, Object> values(Boolean enabled, String sender, String entity) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled != null && enabled);
        m.put("senderId", sender);
        m.put("entityId", entity);
        return m;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
