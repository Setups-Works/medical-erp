package com.setupsworks.marunthagam.modules.hospital.service;

import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.changed;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.notFound;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.rule;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Payer;
import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Insurers, TPAs and companies who pay IP bills (INT-13). */
@Service
public class PayerService {

    @Schema(name = "HospitalPayer")
    public record PayerView(UUID id, String name, String type, String copayPct, boolean active, long version) {
    }

    @Schema(name = "HospitalPayerType")
    public record TypeView(String code, String label) {
    }

    @Schema(name = "HospitalPayers")
    public record Payers(List<PayerView> items, List<TypeView> types, boolean canManage) {
    }

    public record PayerInput(String name, String type, BigDecimal copayPct, boolean active) {
    }

    static final String VIEW = "hospital.ip.view";
    static final String MANAGE = "hospital.claim.manage";

    private final HospitalStore store;
    private final HospitalContext ctx;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PayerService(HospitalStore store, HospitalContext ctx, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.ctx = ctx;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Payers list() {
        permissions.require(VIEW);
        return new Payers(store.payers(ctx.tenant()).stream().map(PayerService::view).toList(),
                store.payerTypes().stream().map(o -> new TypeView(o.code(), o.label())).toList(), permissions.has(MANAGE));
    }

    @Transactional
    public PayerView create(PayerInput in) {
        permissions.require(MANAGE);
        Payer p = checked(Uuids.v7(), in, 0);
        try {
            store.insertPayer(ctx.tenant(), p, ctx.me(), clock.instant());
        } catch (DataIntegrityViolationException e) {
            throw rule("HOSPITAL_PAYER_EXISTS", "A payer with this name already exists.").setProperty("field", "name");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HOSPITAL_PAYER, p.id(), "Payer " + p.name()));
        return view(p);
    }

    @Transactional
    public PayerView update(UUID id, PayerInput in, long version) {
        permissions.require(MANAGE);
        store.payer(ctx.tenant(), id).orElseThrow(() -> notFound("payer"));
        Payer p = checked(id, in, version + 1);
        try {
            if (!store.updatePayer(ctx.tenant(), p, version, ctx.me(), clock.instant())) {
                throw changed();
            }
        } catch (DataIntegrityViolationException e) {
            throw rule("HOSPITAL_PAYER_EXISTS", "A payer with this name already exists.").setProperty("field", "name");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HOSPITAL_PAYER, id, "Payer " + p.name()));
        return view(p);
    }

    private Payer checked(UUID id, PayerInput in, long version) {
        if (store.payerTypes().stream().noneMatch(t -> t.code().equals(in.type()))) {
            throw rule("HOSPITAL_PAYER_TYPE", "Choose a kind of payer.").setProperty("field", "type");
        }
        return new Payer(id, in.name().strip(), in.type(), in.copayPct().setScale(2, RoundingMode.HALF_UP), in.active(), version);
    }

    private static PayerView view(Payer p) {
        return new PayerView(p.id(), p.name(), p.type(), p.copayPct().toPlainString(), p.active(), p.version());
    }
}
