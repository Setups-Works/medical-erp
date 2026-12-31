package com.setupsworks.marunthagam.modules.developer.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore.Delivery;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore.Endpoint;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore.EventType;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Webhooks (ADM-12, /admin/webhooks): where to send messages, about what, and what became of them. */
@Service
public class WebhookService {

    public static final String VIEW = "developer.webhook.view";
    public static final String MANAGE = "developer.webhook.manage";

    private final WebhookStore store;
    private final SensitiveFieldCipher cipher;
    private final DeveloperProperties.Webhook properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    WebhookService(WebhookStore store, SensitiveFieldCipher cipher, DeveloperProperties properties,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.cipher = cipher;
        this.properties = properties.webhook();
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Schema(name = "WebhookEventType")
    public record EventTypeView(String code, String label, String description, String path) {
    }

    /** {@code stoppedReason}: why Marunthagam switched it off itself. */
    @Schema(name = "Webhook")
    public record WebhookView(UUID id, String name, String url, List<String> events, boolean enabled, String stoppedReason,
            String secretHint, Instant createdAt, Instant lastDeliveredAt, long waiting, long failed, long version) {
    }

    /** {@code ready} false: this server has no key to protect secrets with, so none can be added. */
    @Schema(name = "WebhookList")
    public record WebhookList(List<WebhookView> items, List<EventTypeView> events, boolean canManage, boolean ready,
            int maxEndpoints, int tries, int keepDays) {
    }

    /** {@code secret} exists only in this answer. */
    @Schema(name = "WebhookSecret")
    public record WebhookSecret(WebhookView webhook, String secret) {
    }

    @Schema(name = "WebhookMessage")
    public record MessageView(UUID id, UUID webhookId, String event, UUID recordId, String status, int attempts, Instant occurredAt,
            Instant lastAttemptAt, Instant nextAttemptAt, Integer answerStatus, String problem) {
    }

    @Schema(name = "WebhookMessagePage")
    public record MessagePage(List<MessageView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record WebhookInput(String name, String url, List<String> events, boolean enabled) {
    }

    public enum MessageStatus { WAITING, DELIVERED, FAILED }

    @Transactional(readOnly = true)
    public WebhookList list() {
        permissions.require(VIEW);
        return new WebhookList(store.list(TenantContext.requireTenantId()).stream().map(WebhookService::view).toList(),
                store.eventTypes().stream().map(e -> new EventTypeView(e.code(), e.label(), e.description(), e.path())).toList(),
                permissions.has(MANAGE), cipher.ready(), properties.maxEndpoints(), properties.retryAfter().size() + 1,
                properties.keepDays());
    }

    @Transactional
    public WebhookSecret create(WebhookInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<String> events = checkedEvents(in.events());
        String url = checkedUrl(in.url());
        if (store.list(tenantId).size() >= properties.maxEndpoints()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_WEBHOOK_LIMIT",
                    "You already have " + properties.maxEndpoints() + " webhooks. Remove one you no longer use.");
        }
        UUID id = Uuids.v7();
        String secret = newSecret();
        try {
            store.insert(tenantId, id, in.name().trim(), url, events, cipher.seal(tenantId, id, secret), hint(secret), me(),
                    clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.WEBHOOK, id, "Added the webhook " + in.name().trim())
                .after(Map.of("name", in.name().trim(), "url", url, "events", events)));
        return new WebhookSecret(view(find(tenantId, id)), secret);
    }

    @Transactional
    public WebhookView update(UUID id, long version, WebhookInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint before = find(tenantId, id);
        List<String> events = checkedEvents(in.events());
        String url = checkedUrl(in.url());
        try {
            if (!store.update(tenantId, id, version, in.name().trim(), url, events, in.enabled(), me(), clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else changed this just now. Reload to see the latest and try again.");
            }
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.WEBHOOK, id, "Changed the webhook " + in.name().trim())
                .before(Map.of("name", before.name(), "url", before.url(), "events", before.events(), "on", before.enabled()))
                .after(Map.of("name", in.name().trim(), "url", url, "events", events, "on", in.enabled())));
        return view(find(tenantId, id));
    }

    /** The old secret stops at once: both sides must change together. */
    @Transactional
    public WebhookSecret renew(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint e = find(tenantId, id);
        String secret = newSecret();
        store.replaceSecret(tenantId, id, cipher.seal(tenantId, id, secret), hint(secret), me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.RESET, AuditEntity.WEBHOOK, id, "Made a new secret for the webhook " + e.name()));
        return new WebhookSecret(view(find(tenantId, id)), secret);
    }

    @Transactional
    public void delete(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint e = find(tenantId, id);
        store.delete(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.WEBHOOK, id, "Removed the webhook " + e.name())
                .before(Map.of("name", e.name(), "url", e.url())));
    }

    /** Queues a test message; it goes out within seconds and is tried once. */
    @Transactional
    public MessageView test(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint e = find(tenantId, id);
        if (!e.enabled()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_WEBHOOK_OFF", "Switch the webhook on first.");
        }
        UUID message = Uuids.v7();
        store.queueOne(tenantId, message, id, WebhookDelivery.TEST, null, clock.instant());
        audit.record(AuditEvent.of(AuditAction.SEND, AuditEntity.WEBHOOK, id, "Sent a test to the webhook " + e.name()));
        return view(store.findDelivery(tenantId, id, message).orElseThrow());
    }

    @Transactional(readOnly = true)
    public MessagePage messages(UUID id, MessageStatus status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        find(tenantId, id);
        return page(tenantId, id, null, status, page, size);
    }

    /** The messages of all webhooks together, for the developer portal. */
    @Transactional(readOnly = true)
    public MessagePage allMessages(UUID webhookId, String event, MessageStatus status, int page, int size) {
        permissions.require(VIEW);
        return page(TenantContext.requireTenantId(), webhookId, event, status, page, size);
    }

    private MessagePage page(UUID tenantId, UUID webhookId, String event, MessageStatus status, int page, int size) {
        String wanted = status == null ? null : status.name();
        long total = store.countDeliveries(tenantId, webhookId, event, wanted);
        return new MessagePage(store.deliveries(tenantId, webhookId, event, wanted, size, Math.multiplyExact(page, size))
                .stream().map(WebhookService::view).toList(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** Sends a message once more, whether it failed or the program lost it. It keeps its id. */
    @Transactional
    public MessageView again(UUID id, UUID messageId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint e = find(tenantId, id);
        store.findDelivery(tenantId, id, messageId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "DEVELOPER_MESSAGE_NOT_FOUND", "This message is no longer kept."));
        if (!e.enabled()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_WEBHOOK_OFF", "Switch the webhook on first.");
        }
        store.again(tenantId, messageId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.SEND, AuditEntity.WEBHOOK, id, "Sent a message again to the webhook " + e.name()));
        return view(store.findDelivery(tenantId, id, messageId).orElseThrow());
    }

    // ---------------------------------------------------------------- helpers

    private List<String> checkedEvents(List<String> events) {
        Set<String> known = store.eventTypes().stream().map(EventType::code).collect(Collectors.toSet());
        List<String> wanted = events.stream().distinct().toList();
        if (wanted.isEmpty() || !known.containsAll(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "DEVELOPER_EVENT_UNKNOWN", "Choose what to send from the list.");
        }
        return wanted;
    }

    private String checkedUrl(String url) {
        String problem = PublicUrlGuard.problem(url, properties.allowInsecure());
        if (problem != null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "DEVELOPER_WEBHOOK_URL_INVALID", problem);
        }
        return url.trim();
    }

    private Endpoint find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "DEVELOPER_WEBHOOK_NOT_FOUND", "Webhook not found."));
    }

    private static WebhookView view(Endpoint e) {
        return new WebhookView(e.id(), e.name(), e.url(), e.events(), e.enabled(), e.stoppedReason(), e.secretHint(),
                e.createdAt(), e.lastDeliveredAt(), e.waiting(), e.failed(), e.version());
    }

    private static MessageView view(Delivery d) {
        return new MessageView(d.id(), d.endpointId(), d.eventType(), d.recordId(), d.status(), d.attempts(), d.occurredAt(),
                d.lastAttemptAt(), "WAITING".equals(d.status()) ? d.nextAttemptAt() : null, d.answerStatus(), d.problem());
    }

    private static String newSecret() {
        return "whsec_" + OneTimeTokens.newToken();
    }

    private static String hint(String secret) {
        return secret.substring(secret.length() - 4);
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in."));
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_WEBHOOK_NAME_TAKEN",
                "You already have a webhook with that name.");
    }
}
