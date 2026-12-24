package com.setupsworks.marunthagam.modules.channels.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Channel;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Listed;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/** Channel settings, the items listed on each, and the stock sent back to it (OMN-03). */
@Service
public class ChannelService {

    public static final String MANAGE = "online.channel.manage";
    private static final String LIST = "order_channel";

    @Schema(name = "OnlineChannel")
    public record View(String code, String label, boolean enabled, UUID branchId, String shopKey, boolean rxAlways, String stockFeedUrl,
            String authHeader, boolean keySaved, String lastError, java.time.Instant lastPushAt, long version) {
    }

    @Schema(name = "OnlineBranch")
    public record BranchChoice(UUID id, String name) {
    }

    @Schema(name = "OnlineChannels")
    public record Channels(List<View> items, List<BranchChoice> branches, boolean canManage) {
    }

    /** {@code key}: left out keeps the saved one. */
    public record Save(boolean enabled, UUID branchId, boolean rxAlways, boolean rulesConfirmed, String stockFeedUrl, String authHeader, String key) {
    }

    @Schema(name = "OnlineListing")
    public record Item(UUID itemId, String itemName, String externalSku) {
    }

    @Schema(name = "OnlineStockLine")
    public record StockLine(String sku, String name, BigDecimal available) {
    }

    @Schema(name = "OnlineStockFeed")
    public record StockFeed(String channel, List<StockLine> items) {
    }

    private final OnlineStore store;
    private final OnlineContext context;
    private final ChannelProperties properties;
    private final LookupLists lookups;
    private final BranchDirectory branches;
    private final BillingItems items;
    private final SaleStock stock;
    private final StockReservations reservations;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;
    private final HttpClient http;

    ChannelService(OnlineStore store, OnlineContext context, ChannelProperties properties, LookupLists lookups, BranchDirectory branches,
            BillingItems items, SaleStock stock, StockReservations reservations, PermissionChecker permissions, AuditRecorder audit,
            JsonMapper json, Clock clock) {
        this.store = store;
        this.context = context;
        this.properties = properties;
        this.lookups = lookups;
        this.branches = branches;
        this.items = items;
        this.stock = stock;
        this.reservations = reservations;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
        this.http = HttpClient.newBuilder().connectTimeout(properties.timeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Transactional(readOnly = true)
    public Channels list() {
        permissions.require(OnlineOrderService.VIEW);
        Map<String, Channel> saved = store.channels().stream().collect(Collectors.toMap(Channel::code, c -> c));
        return new Channels(lookups.options(LIST).stream().map(o -> view(o.code(), o.label(), saved.get(o.code()))).toList(),
                branches.branches(TenantContext.requireTenantId()).stream().map(b -> new BranchChoice(b.id(), b.name())).toList(),
                permissions.has(MANAGE));
    }

    @Transactional
    public Channels save(String code, Save in, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        known(code);
        Channel before = store.channel(code).orElse(null);
        if (branches.branches(tenantId).stream().noneMatch(b -> b.id().equals(in.branchId()))) {
            throw invalid("branchId", "Choose one of your branches.");
        }
        if (in.enabled() && !in.rulesConfirmed()) {
            throw invalid("rulesConfirmed", "Confirm that you have checked you may take orders this way.");
        }
        String url = blank(in.stockFeedUrl());
        String header = blank(in.authHeader());
        var secret = before == null ? null : before.secret();
        if (url != null) {
            String problem = PublicUrlGuard.problem(url, properties.allowInsecure());
            if (problem != null) {
                throw invalid("stockFeedUrl", problem);
            }
            if (header == null) {
                throw invalid("authHeader", "Give the header the channel expects the key in.");
            }
            // A key saved for one address is not sent to another.
            if (before != null && !url.equals(before.stockFeedUrl())) {
                secret = null;
            }
            if (blank(in.key()) != null) {
                secret = context.seal(tenantId, tenantId, in.key().strip());
            }
            if (secret == null) {
                throw invalid("key", "Enter the key for this address.");
            }
        } else {
            header = null;
            secret = null;
        }
        String shopKey = before == null ? null : before.shopKey();
        if ("CUSTOMER_APP".equals(code) && shopKey == null) {
            byte[] random = new byte[18];
            new SecureRandom().nextBytes(random);
            shopKey = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        }
        var confirmedAt = !in.rulesConfirmed() ? null : before != null && before.rulesConfirmedAt() != null ? before.rulesConfirmedAt() : clock.instant();
        Channel next = new Channel(code, in.enabled(), in.branchId(), shopKey, in.rxAlways(), url, header, secret,
                before == null ? null : before.lastPushAt(), null, confirmedAt, before == null ? -1 : version);
        if (!store.save(next, TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this channel. Refresh and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_CHANNEL, tenantId, (in.enabled() ? "Switched on " : "Saved ") + code + " orders"));
        return list();
    }

    @Transactional(readOnly = true)
    public List<Item> items(String code) {
        permissions.require(OnlineOrderService.VIEW);
        known(code);
        var listed = store.listed(code);
        var names = names(listed);
        return listed.stream().map(l -> new Item(l.itemId(), names.containsKey(l.itemId()) ? names.get(l.itemId()).name() : "", l.externalSku())).toList();
    }

    @Transactional
    public List<Item> listItem(String code, UUID itemId, String sku) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        known(code);
        if (items.find(tenantId, List.of(itemId)).isEmpty()) {
            throw invalid("itemId", "Choose a medicine from your own list.");
        }
        if (store.listed(code).stream().anyMatch(l -> l.externalSku().equals(sku) && !l.itemId().equals(itemId))) {
            throw invalid("externalSku", "Another medicine already uses this channel code.");
        }
        store.list(code, itemId, sku, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_CHANNEL, itemId, "Listed a medicine on " + code));
        return items(code);
    }

    @Transactional
    public List<Item> unlistItem(String code, UUID itemId) {
        permissions.require(MANAGE);
        if (store.unlist(code, itemId)) {
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ONLINE_CHANNEL, itemId, "Took a medicine off " + code));
        }
        return items(code);
    }

    /** What the channel may sell now: stock on hand less what bills and orders already claim. */
    @Transactional(readOnly = true)
    public StockFeed feed(String code) {
        permissions.require(OnlineOrderService.VIEW);
        known(code);
        return build(code);
    }

    /** Sends the feed to the channel's address now; the outcome is kept on the channel. */
    @Transactional
    public Channels push(String code) {
        permissions.require(MANAGE);
        send(code);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_CHANNEL, TenantContext.requireTenantId(), "Sent stock to " + code));
        return list();
    }

    void send(String code) {
        UUID tenantId = TenantContext.requireTenantId();
        Channel c = store.channel(code).filter(x -> x.enabled() && x.stockFeedUrl() != null && x.secret() != null)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ONLINE_NO_STOCK_ADDRESS",
                        "Switch the channel on and save its stock address and key first."));
        String problem = PublicUrlGuard.problem(c.stockFeedUrl(), properties.allowInsecure());
        if (problem == null) {
            try {
                var request = HttpRequest.newBuilder(URI.create(c.stockFeedUrl())).timeout(properties.timeout()).header("Content-Type", "application/json")
                        .header(c.authHeader(), context.open(tenantId, tenantId, c.secret()))
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(build(code)), StandardCharsets.UTF_8)).build();
                int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                problem = status / 100 == 2 ? null : "The channel answered " + status + ".";
            } catch (IOException e) {
                problem = "The channel could not be reached.";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                problem = "The call to the channel was interrupted.";
            }
        }
        // A refusal is shown on the channel, not thrown: the caller's transaction must keep the note.
        store.pushed(code, problem, clock.instant());
    }

    private StockFeed build(String code) {
        UUID tenantId = TenantContext.requireTenantId();
        var channel = store.channel(code).orElse(null);
        var listed = store.listed(code);
        if (channel == null || listed.isEmpty()) {
            return new StockFeed(code, List.of());
        }
        var names = names(listed);
        var available = available(tenantId, channel.branchId(), listed.stream().map(Listed::itemId).toList());
        return new StockFeed(code, listed.stream().map(l -> new StockLine(l.externalSku(),
                names.containsKey(l.itemId()) ? names.get(l.itemId()).name() : "", available.getOrDefault(l.itemId(), BigDecimal.ZERO))).toList());
    }

    Map<UUID, BigDecimal> available(UUID tenantId, UUID branchId, List<UUID> itemIds) {
        Map<UUID, BigDecimal> onHand = new LinkedHashMap<>();
        if (itemIds.isEmpty()) {
            return onHand;
        }
        stock.sellable(tenantId, branchId, itemIds, LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata"))))
                .forEach(b -> onHand.merge(b.itemId(), b.onHandQty(), BigDecimal::add));
        onHand.replaceAll((item, qty) -> qty.subtract(reservations.reservedQty(tenantId, branchId, item)).max(BigDecimal.ZERO)
                .setScale(0, RoundingMode.FLOOR));
        return onHand;
    }

    private Map<UUID, BillingItems.Item> names(List<Listed> listed) {
        return listed.isEmpty() ? Map.of() : items.find(TenantContext.requireTenantId(), listed.stream().map(Listed::itemId).toList()).stream()
                .collect(Collectors.toMap(BillingItems.Item::id, i -> i));
    }

    private void known(String code) {
        if (!lookups.contains(LIST, code)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "ONLINE_CHANNEL_UNKNOWN", "This channel doesn't exist.");
        }
    }

    private static View view(String code, String label, Channel c) {
        return c == null ? new View(code, label, false, null, null, true, null, null, false, null, null, 0)
                : new View(code, label, c.enabled(), c.branchId(), c.shopKey(), c.rxAlways(), c.stockFeedUrl(), c.authHeader(), c.secret() != null,
                        c.lastError(), c.lastPushAt(), c.version());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_INVALID", message).setProperty("field", field);
    }
}
