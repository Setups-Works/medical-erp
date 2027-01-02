package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.LiveSessions;
import com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy;
import com.setupsworks.marunthagam.modules.notification.api.PushPhones;
import com.setupsworks.marunthagam.modules.notification.api.PushSender;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Push;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Receipt;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Result;
import com.setupsworks.marunthagam.modules.notification.api.RecipientRoles;
import com.setupsworks.marunthagam.modules.notification.repository.PushPhoneStore;
import com.setupsworks.marunthagam.modules.notification.repository.PushPhoneStore.Phone;
import com.setupsworks.marunthagam.modules.notification.repository.PushPhoneStore.Ticket;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Push to phones (MF-07). A phone belongs to one sign-in: it gets a push while that session stands and the person is active, and the
 * person's choices have already been applied by {@link NotificationCentreService}. The push says what kind of thing waits
 * ({@code push_text}), never the notice's own words. It is sent after the caller's transaction commits, away from the caller's thread,
 * and a failure is logged only: the notice itself is in the notification centre.
 *
 * <p>The methods here are single statements, so none opens a transaction; registering must first release the phone from any other
 * business, which needs the system scope on a connection of its own.
 */
@Service
public class PushService implements PushPhones {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);
    /** The provider has a receipt after about this long, and forgets it after a day. */
    private static final Duration RECEIPT_READY = Duration.ofMinutes(15);
    private static final Duration RECEIPT_GONE = Duration.ofHours(24);
    private static final int RECEIPTS_PER_CALL = 1000;

    private final PushPhoneStore store;
    private final PushSender sender;
    private final LiveSessions sessions;
    private final RecipientRoles recipients;
    private final List<OutboundPolicy> policies;
    private final Clock clock;
    private final ExecutorService background = Executors.newVirtualThreadPerTaskExecutor();

    PushService(PushPhoneStore store, PushSender sender, LiveSessions sessions, RecipientRoles recipients, List<OutboundPolicy> policies, Clock clock) {
        this.store = store;
        this.sender = sender;
        this.sessions = sessions;
        this.recipients = recipients;
        this.policies = policies;
        this.clock = clock;
    }

    @Schema(name = "PushPhoneState", description = "available: Marunthagam can send pushes at all. registered: this phone gets them.")
    public record PushPhoneState(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean available,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean registered) {
    }

    public PushPhoneState state(UUID sessionId) {
        return new PushPhoneState(sender.enabled(), store.exists(TenantContext.requireTenantId(), me(), session(sessionId)));
    }

    /** This phone, for the signed-in person. Again is fine: it notes that the phone is still there. */
    public PushPhoneState register(UUID sessionId, String token, String platform) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        UUID session = session(sessionId);
        TenantContext.runAsSystem(() -> store.release(token, session));
        store.save(Uuids.v7(), tenantId, userId, session, token, platform, clock.instant());
        // A request that was on its way while the person signed out must not bring the phone back.
        if (sessions.live(List.of(session)).isEmpty()) {
            store.remove(tenantId, userId, session);
            throw unauthenticated();
        }
        return new PushPhoneState(sender.enabled(), true);
    }

    public void remove(UUID sessionId) {
        store.remove(TenantContext.requireTenantId(), me(), session(sessionId));
    }

    @Override
    public void sessionEnded(UUID sessionId) {
        store.removeSession(sessionId);
    }

    /**
     * After the caller's transaction commits, tells this person's phones. A run that raises forty low-stock notices gives one push per
     * person, not forty.
     */
    void after(UUID tenantId, UUID userId, Notice notice) {
        if (!sender.enabled() || policies.stream().anyMatch(p -> p.blocked(tenantId))) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            background.execute(() -> deliver(tenantId, Map.of(new Key(userId, notice.kind()), link(notice))));
            return;
        }
        Batch batch = TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(s -> s instanceof Batch b && b.tenantId.equals(tenantId)).map(Batch.class::cast).findFirst().orElse(null);
        if (batch == null) {
            batch = new Batch(tenantId);
            TransactionSynchronizationManager.registerSynchronization(batch);
        }
        batch.waiting.putIfAbsent(new Key(userId, notice.kind()), link(notice));
    }

    private record Key(UUID userId, String kind) {
    }

    private final class Batch implements TransactionSynchronization {

        private final UUID tenantId;
        private final Map<Key, String> waiting = new LinkedHashMap<>();

        private Batch(UUID tenantId) {
            this.tenantId = tenantId;
        }

        @Override
        public void afterCommit() {
            background.execute(() -> deliver(tenantId, waiting));
        }
    }

    private static String link(Notice notice) {
        return notice.link() == null ? "" : notice.link();
    }

    private void deliver(UUID tenantId, Map<Key, String> waiting) {
        try {
            TenantContext.callAs(tenantId, null, () -> {
                send(tenantId, waiting);
                return null;
            });
        } catch (RuntimeException e) {
            log.warn("push not sent for tenant {}: {}", tenantId, e.getMessage());
        }
    }

    private void send(UUID tenantId, Map<Key, String> waiting) {
        Set<UUID> people = waiting.keySet().stream().map(Key::userId).collect(java.util.stream.Collectors.toSet());
        List<Phone> phones = store.of(tenantId, people);
        if (phones.isEmpty()) {
            return;
        }
        Set<UUID> live = sessions.live(phones.stream().map(Phone::sessionId).toList());
        store.delete(phones.stream().filter(p -> !live.contains(p.sessionId())).map(Phone::id).toList());
        Set<UUID> active = people.stream().filter(u -> recipients.contactOf(u) != null).collect(java.util.stream.Collectors.toSet());

        List<Push> pushes = new ArrayList<>();
        List<UUID> targets = new ArrayList<>();
        waiting.forEach((key, link) -> {
            String title = store.title(key.kind());
            for (Phone phone : phones) {
                if (phone.userId().equals(key.userId()) && live.contains(phone.sessionId()) && active.contains(phone.userId())) {
                    pushes.add(new Push(phone.token(), title, key.kind(), link.isEmpty() ? null : link));
                    targets.add(phone.id());
                }
            }
        });
        if (pushes.isEmpty()) {
            return;
        }
        List<Result> results = sender.send(pushes);
        Set<UUID> gone = new java.util.HashSet<>();
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.state() == PushSender.State.GONE) {
                gone.add(targets.get(i));
            } else if (result.ticket() != null) {
                store.keepTicket(targets.get(i), result.ticket(), clock.instant());
            }
        }
        store.delete(gone);
    }

    /** Apple and Google say only later that the app was removed from a phone; such a phone is forgotten here. */
    @Scheduled(cron = "${meno.push.receipts-cron:0 */15 * * * *}", zone = "Asia/Kolkata")
    void readReceipts() {
        if (!sender.enabled()) {
            return;
        }
        try {
            TenantContext.runAsSystem(this::settle);
        } catch (RuntimeException e) {
            log.warn("push receipts not read: {}", e.getMessage());
        }
    }

    private void settle() {
        Instant now = clock.instant();
        List<Ticket> tickets = store.tickets(now.minus(RECEIPT_READY), RECEIPTS_PER_CALL);
        if (tickets.isEmpty()) {
            return;
        }
        Map<String, Receipt> receipts = sender.receipts(tickets.stream().map(Ticket::ticket).toList());
        Collection<UUID> gone = new ArrayList<>();
        Collection<UUID> done = new ArrayList<>();
        for (Ticket t : tickets) {
            Receipt receipt = receipts.get(t.ticket());
            if (receipt == Receipt.GONE) {
                gone.add(t.phoneId());
            } else if (receipt != null || t.at().isBefore(now.minus(RECEIPT_GONE))) {
                done.add(t.phoneId());
            }
        }
        store.delete(gone);
        store.clearTickets(done);
    }

    @PreDestroy
    void close() {
        background.close();
    }

    /** 401 on purpose: an access token from before this was built has no session in it, and the app then gets a new one by itself. */
    private static UUID session(UUID sessionId) {
        if (sessionId == null) {
            throw unauthenticated();
        }
        return sessionId;
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(PushService::unauthenticated);
    }

    private static MarunthagamException unauthenticated() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED", "Please sign in again.");
    }
}
