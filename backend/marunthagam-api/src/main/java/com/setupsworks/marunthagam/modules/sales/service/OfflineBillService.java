package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.domain.CounterBill;
import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineBillDismissRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineBillSendRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineBillListResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBillResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.OfflineBillMapper;
import com.setupsworks.marunthagam.modules.sales.service.OfflineBillPayloads.AtCounter;
import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Check;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Envelope;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Received;
import com.setupsworks.marunthagam.modules.sync.api.OfflineDocumentPoster;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Receives bills made offline (POS-15, SEC-02). Not transactional on purpose: posting is its own transaction, so a bill
 * that breaks a rule rolls back completely and is then kept in quarantine. The bill is dated the day it was issued at
 * the counter and priced by the server.
 */
@Service
public class OfflineBillService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Duration CLOCK_SLACK = Duration.ofMinutes(10);
    private static final Set<String> SENDERS_TO_RETRY = Set.of("COMMON_UNAUTHENTICATED", "COMMON_PERMISSION_DENIED", "COMMON_IDEMPOTENCY_IN_PROGRESS");

    private final OfflineBills register;
    private final PosBillService bills;
    private final OfflineBillPayloads payloads;
    private final OfflineBillMapper mapper;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final int maxAgeDays;
    private final EntitlementGuard entitlements;
    private final List<OfflineDocumentPoster> posters;

    OfflineBillService(OfflineBills register, PosBillService bills, OfflineBillPayloads payloads, OfflineBillMapper mapper, PermissionChecker permissions, Clock clock,
            EntitlementGuard entitlements, List<OfflineDocumentPoster> posters,
            @Value("${meno.sync.offline-bill-max-age-days:7}") int maxAgeDays) {
        this.register = register;
        this.bills = bills;
        this.payloads = payloads;
        this.mapper = mapper;
        this.permissions = permissions;
        this.clock = clock;
        this.entitlements = entitlements;
        this.posters = posters;
        this.maxAgeDays = maxAgeDays;
    }

    public OfflineBillResponse receive(OfflineBillSendRequest in) {
        Envelope envelope = new Envelope(in.deviceId(), in.key(), in.issuedAt(), in.payload(), in.signature(), payloads.kind(in.payload()));
        return mapper.toResponse(receive(envelope, payloads.bill(in.payload()), payloads.atCounter(in.payload())));
    }

    /** Which permission it needs depends on the kind of document. {@code bill} null: the payload could not be read as one. */
    private Received receive(Envelope envelope, CounterBill bill, AtCounter atCounter) {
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
            PosBillResponse posted = bills.post(atCounter.priced() ? bill.withoutOffers() : bill, envelope.key(), envelope.issuedAt(), atCounter.total(),
                    offlineNumber(envelope.deviceId(), atCounter));
            return new OfflineDocumentPoster.Posted(posted.id(), posted.docNo());
        });
    }

    /** A manager has looked at it: try again. A bill whose signature failed is never posted. */
    public OfflineBillResponse retry(UUID key) {
        Received r = register.find(key).filter(x -> x.status().equals("QUARANTINED")).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "SYNC_OFFLINE_BILL_NOT_FOUND", "There is no quarantined bill with that id."));
        if (!r.signatureOk()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SYNC_OFFLINE_BILL_UNSIGNED",
                    "This bill's signature failed, so it can't be posted. Enter it again by hand if the sale was real.");
        }
        Envelope envelope = new Envelope(r.deviceId(), key, r.issuedAt(), r.payload(), "-", r.kind());
        OfflineDocumentPoster poster = poster(r.kind());
        CounterBill bill = poster == null ? payloads.bill(r.payload()) : null;
        UUID branchId = poster != null ? poster.branchOf(r.payload()) : bill == null ? null : bill.branchId();
        if (!r.branchId().equals(branchId)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SYNC_OFFLINE_BILL_UNREADABLE",
                    "This bill can't be read for its branch.");
        }
        entitlements.requireWritableOn(LocalDate.ofInstant(r.issuedAt(), INDIA));
        // The manager has seen the reason: a bill priced offline is posted at the server's price, still without offers.
        OfflineDocumentPoster.Posted posted = poster != null ? poster.post(envelope, true) : reviewed(bill, envelope, payloads.atCounter(r.payload()));
        return mapper.toResponse(register.posted(envelope, new Check(true, r.branchId(), null, null), posted.id(), posted.docNo()));
    }

    private static final Set<String> NUMBER_PROBLEMS = Set.of("SALES_POS_OFFLINE_NUMBER_USED", "TENANCY_DEVICE_NUMBER_INVALID");

    /** With the number the computer printed; when that can't be used, with the branch's next one. */
    private OfflineDocumentPoster.Posted reviewed(CounterBill read, Envelope envelope, AtCounter atCounter) {
        CounterBill bill = atCounter.priced() ? read.withoutOffers() : read;
        PosBillResponse posted;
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

    private static CounterBill.OfflineNumber offlineNumber(UUID deviceId, AtCounter atCounter) {
        return atCounter.docNo() == null ? null : new CounterBill.OfflineNumber(deviceId, atCounter.docNo());
    }

    /** Null for a bill, and for a kind nobody posts: that is then read as a bill, fails, and waits for a manager. */
    private OfflineDocumentPoster poster(String kind) {
        return posters.stream().filter(p -> p.kind().equals(kind)).findFirst().orElse(null);
    }

    public OfflineBillResponse dismiss(UUID key, OfflineBillDismissRequest in) {
        return mapper.toResponse(register.dismiss(key, in.resolution().strip()));
    }

    public OfflineBillListResponse list(String status) {
        return new OfflineBillListResponse(register.list(status).stream().map(mapper::toResponse).toList());
    }

    private Received post(Envelope envelope, Check check, java.util.function.Supplier<OfflineDocumentPoster.Posted> document) {
        try {
            OfflineDocumentPoster.Posted posted = document.get();
            return register.posted(envelope, check, posted.id(), posted.docNo());
        } catch (MarunthagamException e) {
            // Sign-in, permission and "already being saved" are the sender's to retry; a broken business rule is not.
            if (SENDERS_TO_RETRY.contains(e.code())) {
                throw e;
            }
            return register.quarantined(envelope, check, e.code(), e.getMessage());
        }
    }
}
