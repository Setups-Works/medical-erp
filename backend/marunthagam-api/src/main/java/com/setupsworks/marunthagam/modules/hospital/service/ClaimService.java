package com.setupsworks.marunthagam.modules.hospital.service;

import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.changed;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.notFound;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.rule;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.trim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Claim;
import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Claims on payers (INT-13): the status of the money, not the money itself (receipts stay in accounting). */
@Service
public class ClaimService {

    /** Where a claim may go from each state. */
    private static final Map<String, Set<String>> NEXT = Map.of("DRAFT", Set.of("SUBMITTED"), "SUBMITTED", Set.of("APPROVED", "REJECTED"),
            "APPROVED", Set.of("SETTLED"), "REJECTED", Set.of("SUBMITTED"), "SETTLED", Set.of());

    @Schema(name = "HospitalClaim")
    public record ClaimView(UUID id, UUID admissionId, String ipNo, String payerName, String claimRef, String status, String claimed, String approved,
            String settled, String note, List<String> next, long version) {
    }

    @Schema(name = "HospitalClaims")
    public record Claims(List<ClaimView> items, boolean canManage) {
    }

    public record ClaimChange(String status, String claimRef, BigDecimal approved, BigDecimal settled, String note) {
    }

    private final HospitalStore store;
    private final HospitalContext ctx;
    private final AdmissionService admissions;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ClaimService(HospitalStore store, HospitalContext ctx, AdmissionService admissions, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.ctx = ctx;
        this.admissions = admissions;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Claims list(String status) {
        permissions.require(PayerService.MANAGE);
        return new Claims(store.claims(ctx.tenant(), trim(status)).stream().map(ClaimService::view).toList(), true);
    }

    /** Starts the claim of a discharged admission for the payer's share of its frozen bill; a replay returns it. */
    @Transactional
    public ClaimView start(UUID admissionId) {
        permissions.require(PayerService.MANAGE);
        var a = admissions.own(admissionId, true);
        Claim existing = store.claimOfAdmission(ctx.tenant(), admissionId).orElse(null);
        if (existing != null) {
            return view(existing);
        }
        if (!"DISCHARGED".equals(a.status()) || a.payerId() == null) {
            throw rule("HOSPITAL_CLAIM", "A claim needs a discharged admission with a payer.");
        }
        BigDecimal share = new BigDecimal(admissions.statement(admissionId).payerShare());
        if (share.signum() <= 0) {
            throw rule("HOSPITAL_CLAIM", "The payer owes nothing on this bill.");
        }
        UUID id = Uuids.v7();
        store.insertClaim(ctx.tenant(), id, admissionId, share, ctx.me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HOSPITAL_CLAIM, id, "Claim for IP " + a.ipNo()));
        return view(store.claim(ctx.tenant(), id).orElseThrow());
    }

    @Transactional
    public ClaimView change(UUID id, ClaimChange in, long version) {
        permissions.require(PayerService.MANAGE);
        Claim c = store.claim(ctx.tenant(), id).orElseThrow(() -> notFound("claim"));
        if (!NEXT.get(c.status()).contains(in.status())) {
            throw rule("HOSPITAL_CLAIM_STATE", "The claim can't move to that status from here.").setProperty("field", "status");
        }
        BigDecimal approved = "APPROVED".equals(in.status()) ? amount(in.approved(), c.claimed(), "approved") : "SETTLED".equals(in.status()) ? c.approved() : null;
        BigDecimal settled = "SETTLED".equals(in.status()) ? amount(in.settled(), c.approved(), "settled") : null;
        Claim next = new Claim(id, c.admissionId(), c.ipNo(), c.payerName(), trim(in.claimRef()) == null ? c.claimRef() : trim(in.claimRef()), in.status(),
                c.claimed(), approved, settled, trim(in.note()), version + 1);
        if (!store.updateClaim(ctx.tenant(), next, version, ctx.me(), clock.instant())) {
            throw changed();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HOSPITAL_CLAIM, id, "Claim for IP " + c.ipNo() + " " + in.status().toLowerCase(java.util.Locale.ROOT)));
        return view(next);
    }

    private static BigDecimal amount(BigDecimal given, BigDecimal limit, String field) {
        if (given == null || given.signum() < 0 || given.compareTo(limit) > 0) {
            throw rule("HOSPITAL_CLAIM_AMOUNT", "Give an amount from 0 to " + limit.setScale(2, RoundingMode.HALF_UP).toPlainString() + ".").setProperty("field", field);
        }
        return given.setScale(2, RoundingMode.HALF_UP);
    }

    private static ClaimView view(Claim c) {
        return new ClaimView(c.id(), c.admissionId(), c.ipNo(), c.payerName(), c.claimRef(), c.status(), money(c.claimed()), money(c.approved()), money(c.settled()),
                c.note(), NEXT.get(c.status()).stream().sorted().toList(), c.version());
    }

    private static String money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
