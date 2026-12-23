package com.setupsworks.meno.modules.crm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** NTF-03: sends a bill's number and total to its customer on WhatsApp, with their consent. */
@Service
public class InvoiceShareService {

    public static final String SEND = "sales.invoice.print";

    @Schema(name = "InvoiceShareRequest")
    public record Share(@NotNull UUID invoiceId) {
    }

    @Schema(name = "InvoiceShareResult")
    public record Result(boolean sent, String reason) {
    }

    @Schema(name = "InvoiceShareSettings")
    public record Settings(@Pattern(regexp = "[a-z0-9_]{1,80}") String template) {
    }

    private record Bill(UUID partyId, String docNo, BigDecimal total, String status) {
    }

    private final JdbcTemplate jdbc;
    private final CrmMessenger messenger;
    private final MessageSettingService settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    private final FeedbackService feedback;

    InvoiceShareService(JdbcTemplate jdbc, CrmMessenger messenger, MessageSettingService settings,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, FeedbackService feedback) {
        this.feedback = feedback;
        this.jdbc = jdbc;
        this.messenger = messenger;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Settings read() {
        permissions.require(CampaignService.MANAGE);
        return new Settings(template(TenantContext.requireTenantId()));
    }

    private String template(UUID tenantId) {
        List<String> found = jdbc.queryForList(
                "select invoice_template from crm_message_setting where tenant_id = ?", String.class, tenantId);
        return found.isEmpty() ? null : found.getFirst();
    }

    @Transactional
    public Settings save(Settings in) {
        permissions.require(CampaignService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String template = in.template() == null || in.template().isBlank() ? null : in.template();
        settings.requireApproved(tenantId, template, "template");
        jdbc.update("""
                insert into crm_message_setting (tenant_id, invoice_template, updated_at, updated_by)
                values (?, ?, ?, ?) on conflict (tenant_id) do update set invoice_template = excluded.invoice_template,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                tenantId, template, Timestamp.from(clock.instant()), TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CRM_MESSAGE_SETTING, tenantId,
                "Changed the bill message template"));
        return new Settings(template);
    }

    @Transactional
    public Result share(Share in) {
        permissions.require(SEND);
        UUID tenantId = TenantContext.requireTenantId();
        Bill bill = jdbc.query("""
                select party_id, doc_no, grand_total, status from sales_invoice where tenant_id = ? and id = ?""",
                (rs, i) -> new Bill(rs.getObject("party_id", UUID.class), rs.getString("doc_no"),
                        rs.getBigDecimal("grand_total"), rs.getString("status")),
                tenantId, in.invoiceId()).stream().findFirst().orElseThrow(() -> new MenoException(
                        HttpStatus.NOT_FOUND, "CRM_BILL_NOT_FOUND", "We couldn’t find that bill."));
        if (!"POSTED".equals(bill.status()) || bill.partyId() == null) {
            return new Result(false, "Only a posted bill with a named customer can be sent.");
        }
        String template = template(tenantId);
        if (template == null) {
            return new Result(false, "Choose the bill template under WhatsApp settings first.");
        }
        if (!messenger.enabled()) {
            return new Result(false, "WhatsApp is not connected.");
        }
        // A bill that did not go out may be tried again; one that was sent is not sent twice.
        jdbc.update("""
                delete from crm_message_log where tenant_id = ? and kind = 'INVOICE' and ref_key = ?
                   and status <> 'SENT'""", tenantId, in.invoiceId().toString());
        String total = bill.total().setScale(2, RoundingMode.HALF_UP).toPlainString();
        // ENG-02: with feedback on, the bill goes with its own template and private link. A bill already sent keeps its link.
        boolean alreadySent = jdbc.queryForObject("""
                select count(*) from crm_message_log where tenant_id = ? and kind = 'INVOICE' and ref_key = ?""",
                Long.class, tenantId, in.invoiceId().toString()) > 0;
        var link = alreadySent ? java.util.Optional.<FeedbackService.Link>empty()
                : feedback.linkFor(tenantId, in.invoiceId(), bill.partyId());
        boolean fresh = messenger.send(tenantId, bill.partyId(), "INVOICE", in.invoiceId().toString(), null,
                link.map(FeedbackService.Link::template).orElse(template),
                link.map(l -> List.of(bill.docNo(), total, l.url())).orElseGet(() -> List.of(bill.docNo(), total)));
        var outcome = jdbc.queryForMap("""
                select status, reason from crm_message_log where tenant_id = ? and kind = 'INVOICE' and ref_key = ?""",
                tenantId, in.invoiceId().toString());
        boolean sent = "SENT".equals(outcome.get("status"));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, in.invoiceId(),
                "Shared bill " + bill.docNo() + " on WhatsApp"));
        return new Result(sent, sent ? (fresh ? null : "This bill was already sent.") : (String) outcome.get("reason"));
    }
}
