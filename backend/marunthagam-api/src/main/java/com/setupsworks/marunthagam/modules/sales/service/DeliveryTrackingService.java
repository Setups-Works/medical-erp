package com.setupsworks.marunthagam.modules.sales.service;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryOrder;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryRider;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryStatus;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryTrackingLink;
import com.setupsworks.marunthagam.modules.sales.dto.request.RiderPositionRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryLinkResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryTrackingResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryTrackingStepResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RiderSharingResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.HomeDeliveryMapper;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryOrderRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryRiderRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTrackingRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTrackingRepository.LinkedRider;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTrackingRepository.Tracked;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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

    private final DeliveryTrackingRepository links;
    private final DeliveryOrderRepository orders;
    private final DeliveryRiderRepository riders;
    private final HomeDeliveryMapper mapper;
    private final DeliveryTrackingProperties properties;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    DeliveryTrackingService(DeliveryTrackingRepository links, DeliveryOrderRepository orders, DeliveryRiderRepository riders,
            HomeDeliveryMapper mapper, DeliveryTrackingProperties properties, BranchAccess branchAccess, AuditRecorder audit,
            Clock clock, PlatformTransactionManager transactions) {
        this.links = links;
        this.orders = orders;
        this.riders = riders;
        this.mapper = mapper;
        this.properties = properties;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    // ---------------------------------------------------------------- staff

    @Transactional
    public DeliveryLinkResponse customerLink(UUID orderId) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryOrder order = orders.findByTenantIdAndId(tenantId, orderId).filter(o -> usable(tenantId, o.getBranchId()))
                .orElseThrow(DeliveryTrackingService::notFound);
        if (order.getStatus().finished()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_DELIVERY_FINISHED", "This order is finished, so there is nothing to track.");
        }
        String token = token();
        Instant now = clock.instant();
        links.saveAndFlush(new DeliveryTrackingLink(hash(token), order, TenantContext.userId().orElse(null), now,
                now.plus(properties.linkTtl())));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, orderId, "Tracking link made for the customer"));
        return new DeliveryLinkResponse(properties.customerLinkBase() + token, order.getPhone());
    }

    /** The rider's old link stops working. */
    @Transactional
    public DeliveryLinkResponse riderLink(UUID riderId) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryRider rider = riders.findByTenantIdAndId(tenantId, riderId).filter(r -> usable(tenantId, r.getBranchId()))
                .orElseThrow(DeliveryTrackingService::notFound);
        if (!rider.isActive()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_DELIVERY_RIDER", "Switch the rider on first.");
        }
        String token = token();
        links.putRiderLink(tenantId, riderId, hash(token), TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, riderId, "Location link made for a rider"));
        return new DeliveryLinkResponse(properties.riderLinkBase() + token, rider.getPhone());
    }

    /** May the user work in this branch? */
    private boolean usable(UUID tenantId, UUID branchId) {
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId)).contains(branchId);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DELIVERY_NOT_FOUND", "That delivery record was not found.");
    }

    // ---------------------------------------------------------------- the customer, with only the token

    public DeliveryTrackingResponse track(String token) {
        check(token);
        Instant now = clock.instant();
        return TenantContext.callAsSystem(() -> tx.execute(status -> {
            Tracked f = links.findTracked(hash(token), now.minus(properties.locationMaxAge()))
                    .orElseThrow(DeliveryTrackingService::unknown);
            List<DeliveryTrackingStepResponse> steps = orders.findSteps(f.getTenantId(), f.getOrderId()).stream()
                    .map(mapper::toStep).toList();
            boolean finished = DeliveryStatus.valueOf(f.getStatus()).finished();
            if (!f.getExpiresAt().isAfter(now) || finished && !steps.isEmpty()
                    && steps.getLast().at().plus(properties.closedAfter()).isBefore(now)) {
                throw new MarunthagamException(HttpStatus.GONE, "SALES_TRACKING_CLOSED", "This order is finished, so its tracking link has closed.");
            }
            String map = f.getLatitude() == null ? null : properties.mapLink().replace("{lat}", f.getLatitude().toPlainString()).replace("{lng}", f.getLongitude().toPlainString());
            return new DeliveryTrackingResponse(f.getBusinessName(), f.getShopPhone(), f.getNumber(), f.getStatus(), steps, f.getRiderName(), f.getToPay(), map, f.getLocationAt(),
                    properties.refresh().toSeconds());
        }));
    }

    // ---------------------------------------------------------------- the rider, with only the token

    public RiderSharingResponse sharing(String token) {
        LinkedRider rider = rider(token);
        return TenantContext.callAs(rider.getTenantId(), null, () -> tx.execute(status -> view(rider)));
    }

    /** Keeps the position while the rider has an order out. With none, nothing is kept and {@code sharing} is false. */
    public RiderSharingResponse share(String token, RiderPositionRequest in) {
        LinkedRider rider = rider(token);
        return TenantContext.callAs(rider.getTenantId(), null, () -> tx.execute(status -> {
            // The lock keeps a position from arriving just after the trip ended and its position was removed.
            riders.findForUpdate(rider.getTenantId(), rider.getRiderId());
            links.putLocation(rider.getTenantId(), rider.getRiderId(), in.latitude().setScale(PLACES, RoundingMode.HALF_UP),
                    in.longitude().setScale(PLACES, RoundingMode.HALF_UP), clock.instant());
            return view(rider);
        }));
    }

    public void stop(String token) {
        LinkedRider rider = rider(token);
        TenantContext.callAs(rider.getTenantId(), null, () -> tx.execute(status -> {
            links.removeLocation(rider.getTenantId(), rider.getRiderId());
            return null;
        }));
    }

    private RiderSharingResponse view(LinkedRider rider) {
        return new RiderSharingResponse(rider.getBusinessName(), rider.getRiderName(),
                orders.findNumbersOut(rider.getTenantId(), rider.getRiderId()),
                links.isSharing(rider.getTenantId(), rider.getRiderId(), clock.instant().minus(properties.locationMaxAge())),
                properties.refresh().toSeconds());
    }

    private LinkedRider rider(String token) {
        check(token);
        return TenantContext.callAsSystem(() -> tx.execute(status ->
                links.findRider(hash(token)).orElseThrow(DeliveryTrackingService::unknown)));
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
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_TRACKING_NOT_FOUND", "This link isn’t valid.");
    }
}
