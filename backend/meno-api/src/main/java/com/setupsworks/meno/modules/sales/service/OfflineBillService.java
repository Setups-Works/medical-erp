package com.setupsworks.meno.modules.sales.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.sales.service.PosBillService.NewBill;
import com.setupsworks.meno.modules.sales.service.PosBillService.PosBill;
import com.setupsworks.meno.modules.subscription.api.EntitlementGuard;
import com.setupsworks.meno.modules.sync.api.OfflineBills;
import com.setupsworks.meno.modules.sync.api.OfflineBills.Check;
import com.setupsworks.meno.modules.sync.api.OfflineBills.Envelope;
import com.setupsworks.meno.modules.sync.api.OfflineBills.Received;
import com.setupsworks.meno.security.PermissionChecker;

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

    OfflineBillService(OfflineBills register, PosBillService bills, PermissionChecker permissions, Clock clock,
            EntitlementGuard entitlements,
            @Value("${meno.sync.offline-bill-max-age-days:7}") int maxAgeDays) {
        this.register = register;
        this.bills = bills;
        this.permissions = permissions;
        this.clock = clock;
        this.entitlements = entitlements;
        this.maxAgeDays = maxAgeDays;
    }

    /** @param bill null when the payload could not be read as a bill */
    public Received receive(Envelope envelope, NewBill bill) {
        permissions.require(PosBillService.CREATE);
        Received earlier = register.find(envelope.key()).orElse(null);
        if (earlier != null) {
            return earlier;
        }
        Check check = register.check(envelope);
        if (check.refusal() != null) {
            return register.quarantined(envelope, check, check.refusal(), check.refusalText());
        }
        if (bill == null) {
            return register.quarantined(envelope, check, "INVALID_PAYLOAD", "The bill could not be read.");
        }
        if (!check.branchId().equals(bill.branchId())) {
            return register.quarantined(envelope, check, "WRONG_BRANCH", "The bill is for another branch than this computer's.");
        }
        if (envelope.issuedAt().isAfter(clock.instant().plus(CLOCK_SLACK))) {
            return register.quarantined(envelope, check, "FUTURE_DATE", "The computer's clock is ahead: the bill is dated in the future.");
        }
        if (envelope.issuedAt().isBefore(clock.instant().minus(Duration.ofDays(maxAgeDays)))) {
            return register.quarantined(envelope, check, "TOO_OLD", "The bill is older than " + maxAgeDays + " days.");
        }
        try {
            // LIC-06: a bill made up to the last grace day still syncs, however late it arrives.
            entitlements.requireWritableOn(LocalDate.ofInstant(envelope.issuedAt(), INDIA));
        } catch (MenoException e) {
            return register.quarantined(envelope, check, e.code(), e.getMessage());
        }
        return post(envelope, check, bill);
    }

    /** A manager has looked at it: try again. A bill whose signature failed is never posted. */
    public Received retry(UUID key, NewBillReader reader) {
        permissions.require("sync.device.manage");
        Received r = register.find(key).filter(x -> x.status().equals("QUARANTINED")).orElseThrow(() -> new MenoException(
                HttpStatus.NOT_FOUND, "SYNC_OFFLINE_BILL_NOT_FOUND", "There is no quarantined bill with that id."));
        if (!r.signatureOk()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNC_OFFLINE_BILL_UNSIGNED",
                    "This bill's signature failed, so it can't be posted. Enter it again by hand if the sale was real.");
        }
        NewBill bill = reader.read(r.payload());
        if (bill == null || !r.branchId().equals(bill.branchId())) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNC_OFFLINE_BILL_UNREADABLE",
                    "This bill can't be read for its branch.");
        }
        entitlements.requireWritableOn(LocalDate.ofInstant(r.issuedAt(), INDIA));
        PosBill posted = bills.post(bill, key, LocalDate.ofInstant(r.issuedAt(), INDIA));
        return register.posted(new Envelope(r.deviceId(), key, r.issuedAt(), r.payload(), "-"),
                new Check(true, r.branchId(), null, null), posted.id(), posted.docNo());
    }

    public interface NewBillReader {
        NewBill read(String payload);
    }

    public Received dismiss(UUID key, String resolution) {
        return register.dismiss(key, resolution);
    }

    public List<Received> list(String status) {
        return register.list(status);
    }

    private Received post(Envelope envelope, Check check, NewBill bill) {
        try {
            PosBill posted = bills.post(bill, envelope.key(), LocalDate.ofInstant(envelope.issuedAt(), INDIA));
            return register.posted(envelope, check, posted.id(), posted.docNo());
        } catch (MenoException e) {
            // Sign-in, permission and "already being saved" are the sender's to retry; a broken business rule is not.
            if (e.status() == HttpStatus.UNAUTHORIZED || e.status() == HttpStatus.FORBIDDEN
                    || "COMMON_IDEMPOTENCY_IN_PROGRESS".equals(e.code())) {
                throw e;
            }
            return register.quarantined(envelope, check, e.code(), e.getMessage());
        }
    }
}
