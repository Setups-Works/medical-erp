package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * DLV-02: a private link shows the customer how their order stands and, while it is on the way, where the rider is. The
 * rider shares the position from a private link of their own. Only the last position is kept, only while the rider has an
 * order out, and it is removed when the last one ends. Neither page shows an address, a customer's name or a phone number
 * other than the shop's.
 */
@Service
@EnableConfigurationProperties(DeliveryTrackingProperties.class)
public class DeliveryTrackingService {

    private static final Pattern TOKEN = Pattern.compile("^[0-9a-f]{32}$");
    /** About one metre. */
    private static final int PLACES = 5;

    /** {@code phone}: whom to send it to, as the order or rider has it. */
    @Schema(name = "DeliveryLink")
    public record Link(String url, String phone) {
    }

    @Schema(name = "DeliveryTrackingStep")
    public record Step(String status, Instant at) {
    }

    @Schema(name = "DeliveryTracking")
    public record Tracking(String businessName, String shopPhone, long orderNumber, String status, List<Step> steps,
            String riderName, @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal amountToPay,
            String mapUrl, Instant locationAt, long refreshSeconds) {
    }

    /** {@code ordersOut} 0: nothing to share now. */
    @Schema(name = "RiderSharing")
    public record Sharing(String businessName, String riderName, List<Long> ordersOut, boolean sharing, long refreshSeconds) {
    }

    private record Found(UUID tenantId, UUID orderId, String business, String phone, long number, String status, String rider,
            BigDecimal toPay, BigDecimal lat, BigDecimal lng, Instant at, Instant expiresAt) {
    }

    private record Rider(UUID tenantId, UUID id, String name, String business) {
    }

    private final JdbcTemplate jdbc;
    private final DeliveryTrackingProperties properties;
    private final PermissionChecker permissions;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    DeliveryTrackingService(JdbcTemplate jdbc, DeliveryTrackingProperties properties, PermissionChecker permissions,
            BranchAccess branchAccess, AuditRecorder audit, Clock clock, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.permissions = permissions;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    // ---------------------------------------------------------------- staff

    @Transactional
    public Link customerLink(UUID orderId) {
        permissions.require(HomeDeliveryService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String[] order = own(tenantId, "select branch_id, phone, status from delivery_order where tenant_id = ? and id = ?", orderId);
        if ("DELIVERED".equals(order[1]) || "CANCELLED".equals(order[1])) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_DELIVERY_FINISHED", "This order is finished, so there is nothing to track.");
        }
        String token = token();
        Instant now = clock.instant();
        jdbc.update("insert into delivery_tracking_link (token_hash, tenant_id, order_id, created_at, created_by, expires_at) values (?, ?, ?, ?, ?, ?)",
                hash(token), tenantId, orderId, Timestamp.from(now), TenantContext.userId().orElse(null),
                Timestamp.from(now.plus(properties.linkTtl())));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, orderId, "Tracking link made for the customer"));
        return new Link(properties.customerLinkBase() + token, order[0]);
    }

    /** The rider's old link stops working. */
    @Transactional
    public Link riderLink(UUID riderId) {
        permissions.require(HomeDeliveryService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String[] rider = own(tenantId, "select branch_id, phone, is_active::text from delivery_rider where tenant_id = ? and id = ?", riderId);
        if (!"true".equals(rider[1])) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_DELIVERY_RIDER", "Switch the rider on first.");
        }
        String token = token();
        jdbc.update("""
                insert into delivery_rider_link (tenant_id, rider_id, token_hash, created_at, created_by) values (?, ?, ?, ?, ?)
                on conflict (tenant_id, rider_id) do update set token_hash = excluded.token_hash,
                    created_at = excluded.created_at, created_by = excluded.created_by""",
                tenantId, riderId, hash(token), Timestamp.from(clock.instant()), TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, riderId, "Location link made for a rider"));
        return new Link(properties.riderLinkBase() + token, rider[0]);
    }

    /** Phone and state of a row in a branch the user may work in. */
    private String[] own(UUID tenantId, String sql, UUID id) {
        return jdbc.query(sql, (rs, i) -> {
            UUID branchId = rs.getObject(1, UUID.class);
            return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId)).contains(branchId)
                    ? new String[] { rs.getString(2), rs.getString(3) }
                    : null;
        }, tenantId, id).stream().filter(java.util.Objects::nonNull).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_DELIVERY_NOT_FOUND", "That delivery record was not found."));
    }

    // ---------------------------------------------------------------- the customer, with only the token

    public Tracking track(String token) {
        check(token);
        Instant now = clock.instant();
        return TenantContext.callAsSystem(() -> tx.execute(status -> {
            Found f = jdbc.query("""
                    select l.tenant_id, o.id, t.name, b.phone, o.number, o.status, r.name,
                           case when o.cash_on_delivery and o.status not in ('DELIVERED', 'CANCELLED') then o.amount end,
                           p.latitude, p.longitude, p.at, l.expires_at
                      from delivery_tracking_link l
                      join delivery_order o on o.id = l.order_id and o.tenant_id = l.tenant_id
                      join tenant t on t.id = l.tenant_id
                      join branch b on b.id = o.branch_id
                      left join delivery_rider r on r.id = o.rider_id and r.tenant_id = o.tenant_id and o.status in ('ASSIGNED', 'OUT')
                      left join delivery_rider_location p on p.rider_id = r.id and p.tenant_id = r.tenant_id
                             and o.status = 'OUT' and p.at > ?
                     where l.token_hash = ?""",
                    (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                            rs.getLong(5), rs.getString(6), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                            rs.getBigDecimal(10), rs.getTimestamp(11) == null ? null : rs.getTimestamp(11).toInstant(),
                            rs.getTimestamp(12).toInstant()),
                    Timestamp.from(now.minus(properties.locationMaxAge())), hash(token)).stream().findFirst()
                    .orElseThrow(DeliveryTrackingService::unknown);
            // Who is chosen, and how often that changed, is the shop's own business.
            List<Step> steps = jdbc.query("""
                    select status, at from delivery_order_event where tenant_id = ? and order_id = ? and status <> 'ASSIGNED'
                     order by at, id""", (rs, i) -> new Step(rs.getString(1), rs.getTimestamp(2).toInstant()), f.tenantId(), f.orderId());
            boolean finished = "DELIVERED".equals(f.status()) || "CANCELLED".equals(f.status());
            if (!f.expiresAt().isAfter(now) || finished && !steps.isEmpty()
                    && steps.getLast().at().plus(properties.closedAfter()).isBefore(now)) {
                throw new MarunthagamException(HttpStatus.GONE, "SALES_TRACKING_CLOSED", "This order is finished, so its tracking link has closed.");
            }
            String map = f.lat() == null ? null : properties.mapLink().replace("{lat}", f.lat().toPlainString()).replace("{lng}", f.lng().toPlainString());
            return new Tracking(f.business(), f.phone(), f.number(), f.status(), steps, f.rider(), f.toPay(), map, f.at(),
                    properties.refresh().toSeconds());
        }));
    }

    // ---------------------------------------------------------------- the rider, with only the token

    public Sharing sharing(String token) {
        Rider rider = rider(token);
        return TenantContext.callAs(rider.tenantId(), null, () -> tx.execute(status -> view(rider)));
    }

    /** Keeps the position while the rider has an order out. With none, nothing is kept and {@code sharing} is false. */
    public Sharing share(String token, BigDecimal latitude, BigDecimal longitude) {
        Rider rider = rider(token);
        return TenantContext.callAs(rider.tenantId(), null, () -> tx.execute(status -> {
            // The lock keeps a position from arriving just after the trip ended and its position was removed.
            jdbc.queryForList("select id from delivery_rider where tenant_id = ? and id = ? for update", rider.tenantId(), rider.id());
            jdbc.update("""
                    insert into delivery_rider_location (tenant_id, rider_id, latitude, longitude, at)
                    select r.tenant_id, r.id, ?, ?, ? from delivery_rider r where r.tenant_id = ? and r.id = ?
                       and exists (select 1 from delivery_order o where o.tenant_id = r.tenant_id and o.rider_id = r.id and o.status = 'OUT')
                    on conflict (tenant_id, rider_id) do update set latitude = excluded.latitude,
                        longitude = excluded.longitude, at = excluded.at""",
                    latitude.setScale(PLACES, RoundingMode.HALF_UP), longitude.setScale(PLACES, RoundingMode.HALF_UP),
                    Timestamp.from(clock.instant()), rider.tenantId(), rider.id());
            return view(rider);
        }));
    }

    public void stop(String token) {
        Rider rider = rider(token);
        TenantContext.callAs(rider.tenantId(), null, () -> tx.execute(status -> jdbc.update(
                "delete from delivery_rider_location where tenant_id = ? and rider_id = ?", rider.tenantId(), rider.id())));
    }

    private Sharing view(Rider rider) {
        List<Long> out = jdbc.queryForList("select number from delivery_order where tenant_id = ? and rider_id = ? and status = 'OUT' order by number",
                Long.class, rider.tenantId(), rider.id());
        Integer kept = jdbc.queryForObject("select count(*) from delivery_rider_location where tenant_id = ? and rider_id = ? and at > ?",
                Integer.class, rider.tenantId(), rider.id(), Timestamp.from(clock.instant().minus(properties.locationMaxAge())));
        return new Sharing(rider.business(), rider.name(), out, kept != null && kept > 0, properties.refresh().toSeconds());
    }

    private Rider rider(String token) {
        check(token);
        return TenantContext.callAsSystem(() -> tx.execute(status -> jdbc.query("""
                select l.tenant_id, r.id, r.name, t.name from delivery_rider_link l
                  join delivery_rider r on r.id = l.rider_id and r.tenant_id = l.tenant_id and r.is_active
                  join tenant t on t.id = l.tenant_id
                 where l.token_hash = ?""",
                (rs, i) -> new Rider(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)),
                hash(token)).stream().findFirst().orElseThrow(DeliveryTrackingService::unknown)));
    }

    private String token() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static void check(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw unknown();
        }
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MarunthagamException unknown() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_TRACKING_NOT_FOUND", "This link isn’t valid.");
    }
}
