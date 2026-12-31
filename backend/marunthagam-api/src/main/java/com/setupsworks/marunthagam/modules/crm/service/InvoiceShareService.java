package com.setupsworks.marunthagam.modules.crm.service;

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

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import com.setupsworks.marunthagam.modules.notification.api.BillDocuments;
import com.setupsworks.marunthagam.modules.notification.api.ReadyTemplates;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * NTF-03 / POS-11: sends a bill (number, total and, on WhatsApp, its PDF) to its customer, on WhatsApp with their consent, or by SMS through
 * the business's own DLT template (a message about their own purchase, so no marketing consent; RESEARCHED_ANSWERS R-25).
 */
@Service
public class InvoiceShareService {

    public static final String SEND = "sales.invoice.print";
    static final String SMS_PURPOSE = "INVOICE";
    private static final int SMS_NAME_MAX = 30;
    /** The library wording used until the business chooses its own. */
    private static final String READY_MADE = "bill_ready";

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
    private final TenantSms sms;
    private final ReadyTemplates readyTemplates;
    private final PartyContact contacts;
    private final TransactionTemplate tx;
    private final BillDocuments billDocuments;

    InvoiceShareService(JdbcTemplate jdbc, CrmMessenger messenger, MessageSettingService settings,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, FeedbackService feedback, TenantSms sms,
            PartyContact contacts, PlatformTransactionManager transactions, ReadyTemplates readyTemplates, BillDocuments billDocuments) {
        this.billDocuments = billDocuments;
        this.readyTemplates = readyTemplates;
        this.sms = sms;
        this.contacts = contacts;
        this.tx = new TransactionTemplate(transactions);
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
        Bill bill = bill(tenantId, in.invoiceId());
        if (!"POSTED".equals(bill.status()) || bill.partyId() == null) {
            return new Result(false, "Only a posted bill with a named customer can be sent.");
        }
        String template = template(tenantId);
        if (template == null && readyTemplates.ready(READY_MADE)) {
            template = READY_MADE;
        }
        if (template == null) {
            return new Result(false, "Choose the bill message under WhatsApp settings first.");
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
                link.map(l -> List.of(bill.docNo(), total, l.url())).orElseGet(() -> List.of(bill.docNo(), total)),
                () -> billDocuments.salesBill(in.invoiceId()));
        var outcome = jdbc.queryForMap("""
                select status, reason from crm_message_log where tenant_id = ? and kind = 'INVOICE' and ref_key = ?""",
                tenantId, in.invoiceId().toString());
        boolean sent = "SENT".equals(outcome.get("status"));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, in.invoiceId(),
                "Shared bill " + bill.docNo() + " on WhatsApp"));
        return new Result(sent, sent ? (fresh ? null : "This bill was already sent.") : (String) outcome.get("reason"));
    }

    /** Not one transaction: the message goes to the provider only after the bill has been read, and is logged by the SMS channel. */
    public Result shareBySms(Share in) {
        permissions.require(SEND);
        UUID tenantId = TenantContext.requireTenantId();
        record Target(Bill bill, PartyContact.Contact contact) {
        }
        Target target = tx.execute(s -> {
            Bill bill = bill(tenantId, in.invoiceId());
            return new Target(bill, bill.partyId() == null ? null : contacts.find(tenantId, bill.partyId()).orElse(null));
        });
        Bill bill = target.bill();
        PartyContact.Contact contact = target.contact();
        if (!"POSTED".equals(bill.status()) || contact == null || contact.merged()) {
            return new Result(false, "Only a posted bill with a named customer can be sent.");
        }
        if (contact.phone() == null || contact.phone().isBlank()) {
            return new Result(false, "This customer has no mobile number.");
        }
        if (!sms.ready(SMS_PURPOSE)) {
            return new Result(false, "SMS is not ready: switch it on and add the bill template under Admin, Integrations, SMS. Marunthagam also needs an SMS provider on the server.");
        }
        String name = contact.name().strip();
        var result = sms.send(SMS_PURPOSE, "+91" + contact.phone(), List.of(
                name.length() > SMS_NAME_MAX ? name.substring(0, SMS_NAME_MAX) : name, bill.docNo(),
                bill.total().setScale(2, RoundingMode.HALF_UP).toPlainString()));
        if (result.sent()) {
            tx.executeWithoutResult(s -> audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE,
                    in.invoiceId(), "Shared bill " + bill.docNo() + " by SMS")));
        }
        return new Result(result.sent(), result.sent() ? null : result.error());
    }

    private Bill bill(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select party_id, doc_no, grand_total, status from sales_invoice where tenant_id = ? and id = ?""",
                (rs, i) -> new Bill(rs.getObject("party_id", UUID.class), rs.getString("doc_no"),
                        rs.getBigDecimal("grand_total"), rs.getString("status")),
                tenantId, invoiceId).stream().findFirst().orElseThrow(() -> new MarunthagamException(
                        HttpStatus.NOT_FOUND, "CRM_BILL_NOT_FOUND", "We couldn’t find that bill."));
    }
}
