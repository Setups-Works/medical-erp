package com.setupsworks.marunthagam.modules.sync.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills;
import com.setupsworks.marunthagam.modules.sync.domain.Device;
import com.setupsworks.marunthagam.modules.sync.repository.DeviceRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

/**
 * The register of offline bills (SEC-02, ADR-0016). A bill with a bad signature, or from a retired or unknown device,
 * is quarantined: kept, shown to the people who manage devices and never posted on its own.
 */
@Service
class OfflineBillRegister implements OfflineBills {

    private static final int LIST_LIMIT = 200;

    private final NamedParameterJdbcTemplate jdbc;
    private final DeviceRepository devices;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AlertRecipients recipients;
    private final InAppNotifier notifier;
    private final Clock clock;

    OfflineBillRegister(NamedParameterJdbcTemplate jdbc, DeviceRepository devices, PermissionChecker permissions,
            AuditRecorder audit, AlertRecipients recipients, InAppNotifier notifier, Clock clock) {
        this.jdbc = jdbc;
        this.devices = devices;
        this.permissions = permissions;
        this.audit = audit;
        this.recipients = recipients;
        this.notifier = notifier;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Check check(Envelope e) {
        Device device = devices.findByIdAndTenantId(e.deviceId(), TenantContext.requireTenantId()).orElse(null);
        if (device == null) {
            return new Check(false, null, "DEVICE_UNKNOWN", "This computer is not registered.");
        }
        boolean ok = OfflineSignature.verify(device.getPublicKey(), e);
        if (!ok) {
            return new Check(false, device.getBranchId(), "BAD_SIGNATURE",
                    "The signature does not match this computer's key.");
        }
        if (device.getStatus() != Device.Status.ACTIVE) {
            return new Check(true, device.getBranchId(), "DEVICE_RETIRED", "This computer has been retired.");
        }
        device.synced(clock.instant());
        return new Check(true, device.getBranchId(), null, null);
    }

    @Override
    @Transactional
    public Optional<UUID> syncedBranch(UUID deviceId) {
        return devices.findByIdAndTenantId(deviceId, TenantContext.requireTenantId())
                .filter(d -> d.getStatus() == Device.Status.ACTIVE).map(d -> {
                    d.synced(clock.instant());
                    return d.getBranchId();
                });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Received> find(UUID key) {
        return jdbc.query("select * from offline_bill where tenant_id = :t and id = :id",
                params().addValue("id", key), OfflineBillRegister::row).stream().findFirst();
    }

    @Override
    @Transactional
    public Received posted(Envelope e, Check check, UUID invoiceId, String docNo) {
        save(e, check, "POSTED", null, null, invoiceId, docNo);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DEVICE, e.deviceId(),
                "Offline " + word(e) + " " + docNo + " accepted"));
        return find(e.key()).orElseThrow();
    }

    @Override
    @Transactional
    public Received quarantined(Envelope e, Check check, String reasonCode, String reasonText) {
        String text = reasonText == null || reasonText.length() <= 500 ? reasonText : reasonText.substring(0, 500);
        save(e, check, "QUARANTINED", reasonCode, text, null, null);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DEVICE, e.deviceId(),
                "Offline " + word(e) + " quarantined: " + reasonCode));
        InAppNotifier.Notice notice = new InAppNotifier.Notice("OFFLINE_BILL_QUARANTINED",
                InAppNotifier.Severity.CRITICAL, "An offline " + word(e) + " was quarantined", text, "/admin/devices/");
        recipients.holdersOf(TenantContext.requireTenantId(), DeviceService.MANAGE)
                .forEach(user -> notifier.notify(user, notice));
        return find(e.key()).orElseThrow();
    }

    @Override
    @Transactional
    public Received dismiss(UUID key, String resolution) {
        permissions.require(DeviceService.MANAGE);
        int changed = jdbc.update("""
                update offline_bill set status = 'DISMISSED', resolution = :resolution, updated_at = :now,
                       updated_by = :user, version = version + 1
                 where tenant_id = :t and id = :id and status = 'QUARANTINED'""",
                params().addValue("id", key).addValue("resolution", resolution)
                        .addValue("now", Timestamp.from(clock.instant()))
                        .addValue("user", TenantContext.userId().orElse(null)));
        if (changed == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SYNC_OFFLINE_BILL_NOT_FOUND",
                    "There is no quarantined bill with that id.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DEVICE, key, "Quarantined offline bill dismissed"));
        return find(key).orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Received> list(String status) {
        permissions.require(DeviceService.VIEW);
        return jdbc.query("""
                select * from offline_bill where tenant_id = :t and status = :status
                 order by created_at desc, id limit :limit""",
                params().addValue("status", status).addValue("limit", LIST_LIMIT), OfflineBillRegister::row);
    }

    private static String word(Envelope e) {
        return BILL.equals(e.kind()) ? "bill" : "return";
    }

    private void save(Envelope e, Check check, String status, String code, String text, UUID invoiceId,
            String docNo) {
        jdbc.update("""
                insert into offline_bill (id, tenant_id, device_id, branch_id, issued_at, payload, signature,
                    signature_ok, status, reason_code, reason_text, invoice_id, doc_no, kind, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :t, :device, :branch, :issued, :payload, :signature, :ok, :status, :code, :text,
                    :invoice, :docNo, :kind, :now, :user, :now, :user)
                on conflict (id) do update set status = excluded.status, reason_code = excluded.reason_code,
                    reason_text = excluded.reason_text, invoice_id = excluded.invoice_id, doc_no = excluded.doc_no,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                    version = offline_bill.version + 1
                 where offline_bill.tenant_id = excluded.tenant_id and offline_bill.status = 'QUARANTINED'""",
                params().addValue("id", e.key()).addValue("device", e.deviceId())
                        .addValue("branch", check.branchId()).addValue("issued", Timestamp.from(e.issuedAt()))
                        .addValue("payload", e.payload()).addValue("signature", e.signature())
                        .addValue("ok", check.signatureOk()).addValue("status", status).addValue("code", code)
                        .addValue("text", text).addValue("invoice", invoiceId).addValue("docNo", docNo).addValue("kind", e.kind())
                        .addValue("now", Timestamp.from(clock.instant()))
                        .addValue("user", TenantContext.userId().orElse(null)));
    }

    private static MapSqlParameterSource params() {
        return new MapSqlParameterSource("t", TenantContext.requireTenantId());
    }

    private static Received row(ResultSet rs, int n) throws SQLException {
        return new Received(rs.getObject("id", UUID.class), rs.getObject("device_id", UUID.class),
                rs.getObject("branch_id", UUID.class), rs.getTimestamp("issued_at").toInstant(),
                rs.getString("payload"), rs.getBoolean("signature_ok"), rs.getString("status"),
                rs.getString("reason_code"), rs.getString("reason_text"), rs.getObject("invoice_id", UUID.class),
                rs.getString("doc_no"), rs.getString("resolution"), rs.getTimestamp("created_at").toInstant(), rs.getString("kind"));
    }
}
