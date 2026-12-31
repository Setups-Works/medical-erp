package com.setupsworks.marunthagam.modules.channels.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Line;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ItemMatching;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppMessageReceived;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Orders arriving from outside: marketplaces and online shops (INT-06, OMN-03), WhatsApp (OMN-04), the order page (OMN-02). */
@Service
public class IntakeService {

    public record IncomingLine(String sku, UUID itemId, String name, BigDecimal qty) {
    }

    public record Incoming(String channel, String externalRef, Details details, List<IncomingLine> lines, UUID fileId) {
    }

    @Schema(name = "OnlineTaken")
    public record Taken(UUID id, String status, boolean replayed) {
    }

    private final OnlineStore store;
    private final OnlineContext context;
    private final ChannelProperties properties;
    private final ItemMatching matching;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    IntakeService(OnlineStore store, OnlineContext context, ChannelProperties properties, ItemMatching matching, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.context = context;
        this.properties = properties;
        this.matching = matching;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** A marketplace connector or online shop, with an API key. */
    @Transactional
    public Taken api(Incoming order) {
        permissions.require(OnlineOrderService.MANAGE);
        if ("CUSTOMER_APP".equals(order.channel()) || "WHATSAPP".equals(order.channel())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_CHANNEL_INVALID", "That channel does not take orders this way.").setProperty("field", "channel");
        }
        return take(order);
    }

    /** The status of an order a connector sent. */
    @Transactional(readOnly = true)
    public Taken status(String channel, String externalRef) {
        permissions.require(OnlineOrderService.VIEW);
        return store.byRef(channel, externalRef).map(o -> new Taken(o.id(), o.status(), true))
                .orElseThrow(OnlineOrderService::notFound);
    }

    /** Stores the order once per channel and reference; the channel must be switched on. */
    Taken take(Incoming in) {
        var channel = store.channel(in.channel()).filter(OnlineStore.Channel::enabled)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT, "ONLINE_CHANNEL_OFF", "This order channel is not switched on."));
        var earlier = store.byRef(in.channel(), in.externalRef());
        if (earlier.isPresent()) {
            return new Taken(earlier.get().id(), earlier.get().status(), true);
        }
        if (in.lines().size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_TOO_MANY_LINES", "An order takes at most " + properties.maxLines() + " lines.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = Uuids.v7();
        if (!store.insert(id, channel.branchId(), in.channel(), in.externalRef(), context.seal(tenantId, id, in.details()), null, in.fileId(), null, clock.instant())) {
            var won = store.byRef(in.channel(), in.externalRef()).orElseThrow(OnlineOrderService::notFound);
            return new Taken(won.id(), won.status(), true);
        }
        store.replaceLines(id, lines(tenantId, in.channel(), in.lines()));
        received(id, in.channel());
        return new Taken(id, "NEW", false);
    }

    private List<Line> lines(UUID tenantId, String channel, List<IncomingLine> incoming) {
        var listed = store.listed(channel);
        List<Line> lines = new ArrayList<>();
        for (IncomingLine l : incoming) {
            UUID item = l.itemId() != null ? l.itemId()
                    : listed.stream().filter(x -> x.externalSku().equals(l.sku())).map(OnlineStore.Listed::itemId).findFirst()
                            .or(() -> l.name() == null || l.name().isBlank() ? java.util.Optional.empty()
                                    : matching.match(tenantId, new ItemMatching.Foreign(l.name(), null, null, null, null, null, List.of())).map(ItemMatching.Match::itemId))
                            .orElse(null);
            String text = l.name() != null && !l.name().isBlank() ? l.name().strip() : l.sku() != null ? l.sku() : "Item";
            lines.add(new Line(lines.size() + 1, text.length() > 200 ? text.substring(0, 200) : text, item, l.qty()));
        }
        return lines;
    }

    /** Runs inside the webhook's transaction. A customer's later messages join the order nobody has taken up yet. */
    @EventListener
    void on(WhatsAppMessageReceived message) {
        var channel = store.channel("WHATSAPP").filter(OnlineStore.Channel::enabled).orElse(null);
        if (channel == null || store.byRef("WHATSAPP", message.messageId()).isPresent()) {
            return;
        }
        UUID tenantId = message.tenantId();
        String phoneHash = hash(tenantId + "|" + message.from());
        var open = store.openByPhone("WHATSAPP", phoneHash).orElse(null);
        String text = message.text() == null ? "" : message.text().strip();
        List<Line> more = new ArrayList<>(open == null ? List.of() : store.lines(open.id()));
        // Meta repeats a message it got no answer for; the same words again from the same number add nothing.
        Details before = open == null ? null : context.details(tenantId, open.id(), open.details());
        if (before != null && message.mediaId() == null && before.note() != null && before.note().lines().anyMatch(text::equals)) {
            return;
        }
        for (String line : text.split("\\R")) {
            if (!line.isBlank() && more.size() < properties.maxLines()) {
                String l = line.strip();
                more.add(new Line(more.size() + 1, l.length() > 200 ? l.substring(0, 200) : l, null, null));
            }
        }
        String note = before == null || before.note() == null ? text : (before.note() + "\n" + text).strip();
        Details details = new Details(message.name() == null || message.name().isBlank() ? message.from() : message.name(), message.from(), null,
                note.length() > 4000 ? note.substring(0, 4000) : note);
        UUID id = open == null ? Uuids.v7() : open.id();
        if (open == null) {
            store.insert(id, channel.branchId(), "WHATSAPP", message.messageId(), context.seal(tenantId, id, details), phoneHash, null, message.mediaId(), clock.instant());
            received(id, "WHATSAPP");
        } else {
            store.append(id, context.seal(tenantId, id, details), message.mediaId(), clock.instant());
        }
        store.replaceLines(id, more);
    }

    private void received(UUID id, String channel) {
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ONLINE_ORDER, id, "Online order received by " + channel));
    }

    static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
