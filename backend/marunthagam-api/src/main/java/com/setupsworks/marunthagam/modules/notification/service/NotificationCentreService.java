package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.repository.NotificationStore;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The in-app notification centre (NTF-01): the signed-in person's own notifications. Reading and marking read need no
 * permission beyond being signed in (it is your own inbox); the tenant and the person both come from the token, never
 * from the request, so another person's notification is simply "not found". Marking read is personal state, not
 * business data, so it is not audited (see AgentGuardsTest NOT_AUDITED).
 */
@Service
public class NotificationCentreService implements InAppNotifier {

    private static final int KIND_MAX = 30;
    private static final int TITLE_MAX = 120;
    private static final int BODY_MAX = 500;

    private final NotificationStore store;
    private final NotificationChoiceService choices;
    private final NotificationChannelService channels;
    private final PushService push;
    private final Clock clock;

    NotificationCentreService(NotificationStore store, NotificationChoiceService choices,
            NotificationChannelService channels, PushService push, Clock clock) {
        this.store = store;
        this.choices = choices;
        this.channels = channels;
        this.push = push;
        this.clock = clock;
    }

    @Schema(name = "NotificationView")
    public record NotificationItem(UUID id, String kind, String severity, String title, String body, String link,
            java.time.Instant createdAt, boolean read) {
    }

    @Schema(name = "NotificationPage")
    public record NotificationPage(List<NotificationItem> items, int page, int size, long totalItems, int totalPages,
            long unreadCount) {
    }

    @Schema(name = "UnreadCount")
    public record UnreadCount(long count) {
    }

    @Schema(name = "MarkedRead")
    public record MarkedRead(int updated) {
    }

    @Transactional(readOnly = true)
    public NotificationPage list(boolean unreadOnly, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        NotificationStore.Page rows = store.page(tenantId, userId, unreadOnly, size, (long) page * size);
        int totalPages = (int) Math.ceil(rows.total() / (double) size);
        return new NotificationPage(rows.rows().stream().map(NotificationCentreService::item).toList(), page, size,
                rows.total(), totalPages, store.unreadCount(tenantId, userId));
    }

    @Transactional(readOnly = true)
    public UnreadCount unreadCount() {
        return new UnreadCount(store.unreadCount(TenantContext.requireTenantId(), me()));
    }

    /** Marks one of my notifications read; already read is fine. Someone else's (or unknown) is 404. */
    @Transactional
    public void markRead(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        if (!store.exists(tenantId, userId, id)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "We couldn't find this notification.");
        }
        store.markRead(tenantId, userId, id, clock.instant());
    }

    @Transactional
    public MarkedRead markAllRead() {
        return new MarkedRead(store.markAllRead(TenantContext.requireTenantId(), me(), clock.instant()));
    }

    @Override
    @Transactional
    public UUID notify(UUID userId, Notice notice) {
        UUID tenantId = TenantContext.requireTenantId();
        check(userId != null, "userId is required");
        check(notice != null && notice.severity() != null, "a notice with a severity is required");
        check(notice.kind() != null && notice.kind().matches("[A-Z][A-Z_]{1," + (KIND_MAX - 1) + "}"),
                "kind must be 2 to " + KIND_MAX + " upper-case letters or underscores");
        check(trimmedWithin(notice.title(), TITLE_MAX, false), "title must be 1 to " + TITLE_MAX + " characters");
        check(trimmedWithin(notice.body(), BODY_MAX, true), "body must be 1 to " + BODY_MAX + " characters");
        check(notice.link() == null || notice.link().matches("/[A-Za-z0-9/_?=&.#-]{0,199}"),
                "link must be an in-app path starting with /");
        check(store.userExists(tenantId, userId), "the person is not in this business");
        if (!choices.delivers(tenantId, userId, notice.kind())) {
            return null; // switched off for this person or all of their roles (ADM-04)
        }
        UUID id = Uuids.v7();
        store.insert(id, tenantId, userId, notice.kind(), notice.severity().name(), notice.title(), notice.body(),
                notice.link(), TenantContext.userId().orElse(null), clock.instant());
        channels.fanOut(tenantId, userId, notice);
        push.after(tenantId, userId, notice);
        return id;
    }

    private static boolean trimmedWithin(String text, int max, boolean optional) {
        if (text == null) {
            return optional;
        }
        return !text.isEmpty() && text.equals(text.strip()) && text.length() <= max;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in again."));
    }

    private static NotificationItem item(NotificationStore.Row r) {
        return new NotificationItem(r.id(), r.kind(), r.severity(), r.title(), r.body(), r.link(), r.createdAt(),
                r.readAt() != null);
    }
}
