package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.NewBill;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosBill;
import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Check;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Envelope;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Received;
import com.setupsworks.marunthagam.modules.sync.api.OfflineDocumentPoster;
import com.setupsworks.marunthagam.security.PermissionChecker;

/**
 * Receives bills made offline (POS-15, SEC-02). Not transactional on purpose: posting is its own transaction, so a bill
 * that breaks a rule rolls back completely and is then kept in quarantine. The bill is dated the day it was issued at
 * the counter and priced by the server.
 */
@Service
public class OfflineBillService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Duration CLOCK_SLACK = Duration.ofMinutes(10);

    private final OfflineBills register;
    private final PosBillService bills;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final int maxAgeDays;
    private final EntitlementGuard entitlements;
    private final List<OfflineDocumentPoster> posters;

    OfflineBillService(OfflineBills register, PosBillService bills, PermissionChecker permissions, Clock clock,
            EntitlementGuard entitlements, List<OfflineDocumentPoster> posters,
            @Value("${meno.sync.offline-bill-max-age-days:7}") int maxAgeDays) {
        this.register = register;
        this.bills = bills;
        this.permissions = permissions;
        this.clock = clock;
        this.entitlements = entitlements;
        this.posters = posters;
        this.maxAgeDays = maxAgeDays;
    }

    /**
     * What the counter did offline (DSK-02), from the signed payload. {@code priced}: it priced the bill itself, without
     * offers. {@code total}: what it took from the customer, when it knew. {@code docNo}: the number it printed.
     */
    public record AtCounter(boolean priced, BigDecimal total, String docNo) {
        public static final AtCounter UNKNOWN = new AtCounter(false, null, null);
    }

    /** @param bill null when the payload could not be read as a bill */
    public Received receive(Envelope envelope, NewBill bill, AtCounter atCounter) {
        OfflineDocumentPoster poster = poster(envelope.kind());
        if (poster == null) {
            permissions.require(PosBillService.CREATE);
        } else {
            poster.authorise();
        }
        Received earlier = register.find(envelope.key()).orElse(null);
        if (earlier != null) {
            return earlier;
        }
        Check check = register.check(envelope);
        if (check.refusal() != null) {
            return register.quarantined(envelope, check, check.refusal(), check.refusalText());
        }
        UUID branchId = poster != null ? poster.branchOf(envelope.payload()) : bill == null ? null : bill.branchId();
        if (branchId == null) {
            return register.quarantined(envelope, check, "INVALID_PAYLOAD", "It could not be read.");
        }
        if (!check.branchId().equals(branchId)) {
            return register.quarantined(envelope, check, "WRONG_BRANCH", "It is for another branch than this computer's.");
        }
        if (envelope.issuedAt().isAfter(clock.instant().plus(CLOCK_SLACK))) {
            return register.quarantined(envelope, check, "FUTURE_DATE", "The computer's clock is ahead: it is dated in the future.");
        }
        if (envelope.issuedAt().isBefore(clock.instant().minus(Duration.ofDays(maxAgeDays)))) {
            return register.quarantined(envelope, check, "TOO_OLD", "It is older than " + maxAgeDays + " days.");
        }
        try {
            // LIC-06: a bill made up to the last grace day still syncs, however late it arrives.
            entitlements.requireWritableOn(LocalDate.ofInstant(envelope.issuedAt(), INDIA));
        } catch (MarunthagamException e) {
            return register.quarantined(envelope, check, e.code(), e.getMessage());
        }
        return post(envelope, check, () -> {
            if (poster != null) {
                return poster.post(envelope, false);
            }
            PosBill posted = bills.post(atCounter.priced() ? bill.withoutOffers() : bill, envelope.key(), envelope.issuedAt(), atCounter.total(),
                    offlineNumber(envelope.deviceId(), atCounter));
            return new OfflineDocumentPoster.Posted(posted.id(), posted.docNo());
        });
    }

    /** A manager has looked at it: try again. A bill whose signature failed is never posted. */
    public Received retry(UUID key, NewBillReader reader) {
        permissions.require("sync.device.manage");
        Received r = register.find(key).filter(x -> x.status().equals("QUARANTINED")).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "SYNC_OFFLINE_BILL_NOT_FOUND", "There is no quarantined bill with that id."));
        if (!r.signatureOk()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNC_OFFLINE_BILL_UNSIGNED",
                    "This bill's signature failed, so it can't be posted. Enter it again by hand if the sale was real.");
        }
        Envelope envelope = new Envelope(r.deviceId(), key, r.issuedAt(), r.payload(), "-", r.kind());
        OfflineDocumentPoster poster = poster(r.kind());
        NewBill bill = poster == null ? reader.read(r.payload()) : null;
        UUID branchId = poster != null ? poster.branchOf(r.payload()) : bill == null ? null : bill.branchId();
        if (!r.branchId().equals(branchId)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNC_OFFLINE_BILL_UNREADABLE",
                    "This bill can't be read for its branch.");
        }
        entitlements.requireWritableOn(LocalDate.ofInstant(r.issuedAt(), INDIA));
        // The manager has seen the reason: a bill priced offline is posted at the server's price, still without offers.
        OfflineDocumentPoster.Posted posted = poster != null ? poster.post(envelope, true) : reviewed(bill, envelope, reader.atCounter(r.payload()));
        return register.posted(envelope, new Check(true, r.branchId(), null, null), posted.id(), posted.docNo());
    }

    private static final java.util.Set<String> NUMBER_PROBLEMS = java.util.Set.of("SALES_POS_OFFLINE_NUMBER_USED", "TENANCY_DEVICE_NUMBER_INVALID");

    /** With the number the computer printed; when that can't be used, with the branch's next one. */
    private OfflineDocumentPoster.Posted reviewed(NewBill read, Envelope envelope, AtCounter atCounter) {
        NewBill bill = atCounter.priced() ? read.withoutOffers() : read;
        PosBill posted;
        try {
            posted = bills.post(bill, envelope.key(), envelope.issuedAt(), null, offlineNumber(envelope.deviceId(), atCounter));
        } catch (MarunthagamException e) {
            if (!NUMBER_PROBLEMS.contains(e.code())) {
                throw e;
            }
            posted = bills.post(bill, envelope.key(), envelope.issuedAt(), null, null);
        }
        return new OfflineDocumentPoster.Posted(posted.id(), posted.docNo());
    }

    private static PosBillService.OfflineNumber offlineNumber(UUID deviceId, AtCounter atCounter) {
        return atCounter.docNo() == null ? null : new PosBillService.OfflineNumber(deviceId, atCounter.docNo());
    }

    /** Null for a bill, and for a kind nobody posts: that is then read as a bill, fails, and waits for a manager. */
    private OfflineDocumentPoster poster(String kind) {
        return posters.stream().filter(p -> p.kind().equals(kind)).findFirst().orElse(null);
    }

    public interface NewBillReader {
        NewBill read(String payload);

        AtCounter atCounter(String payload);
    }

    public Received dismiss(UUID key, String resolution) {
        return register.dismiss(key, resolution);
    }

    public List<Received> list(String status) {
        return register.list(status);
    }

    private Received post(Envelope envelope, Check check, java.util.function.Supplier<OfflineDocumentPoster.Posted> document) {
        try {
            OfflineDocumentPoster.Posted posted = document.get();
            return register.posted(envelope, check, posted.id(), posted.docNo());
        } catch (MarunthagamException e) {
            // Sign-in, permission and "already being saved" are the sender's to retry; a broken business rule is not.
            if (e.status() == HttpStatus.UNAUTHORIZED || e.status() == HttpStatus.FORBIDDEN
                    || "COMMON_IDEMPOTENCY_IN_PROGRESS".equals(e.code())) {
                throw e;
            }
            return register.quarantined(envelope, check, e.code(), e.getMessage());
        }
    }
}
