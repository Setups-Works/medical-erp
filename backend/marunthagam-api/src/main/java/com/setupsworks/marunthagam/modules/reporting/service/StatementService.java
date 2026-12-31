package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntFunction;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import com.setupsworks.marunthagam.modules.reporting.repository.StatementStore;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Account statements of customers and suppliers (PTY-13): the ledger of a period as a PDF, and sending it to the party by
 * email (the PDF attached) or WhatsApp (an approved template with the period and closing balance; WhatsApp templates carry
 * no file). The figures are the party's own ledger, so a statement always agrees with the Ledger page. Download needs
 * {@code party.ledger.view}; sending also needs {@code party.statement.send}. Sending only goes where the party's own record
 * has an address, WhatsApp only to a party that opted in, and only when the channel is set up; each attempt is recorded
 * ({@code statement_send}) and audited. Nothing here changes a ledger.
 */
@Service
public class StatementService {

    public static final String SEND = "party.statement.send";

    public enum Kind { CUSTOMER, SUPPLIER }

    @Schema(name = "StatementSendRequest")
    public record SendRequest(String channel, LocalDate from, LocalDate to) {
    }

    @Schema(name = "StatementSendView")
    public record SendView(UUID id, String channel, LocalDate from, LocalDate to, String closingAmount,
            String closingSide, String recipient, String status, Instant sentAt) {
    }

    @Schema(name = "StatementChannels")
    public record Channels(boolean email, boolean whatsapp, boolean hasEmail, boolean hasPhone, boolean whatsappOptIn,
            List<SendView> history) {
    }

    public record File(String fileName, byte[] pdf) {
    }

    private record Loaded(String partyName, String partyLine, String opening, List<StatementPdf.Line> lines,
            String totalDebit, String totalCredit, String closing, String closingAmount, String closingSide) {
    }

    private record Built(Loaded loaded, byte[] pdf, String company) {
    }

    private record Entry(LocalDate date, String docType, String docNo, String debit, String credit, String balance,
            String side) {
    }

    /** One page of either ledger, in one shape. */
    private static final class Shape {
        String name;
        String line;
        String openingAmount;
        String openingSide;
        String closingAmount;
        String closingSide;
        final List<Entry> entries = new ArrayList<>();
        long totalItems;
        int totalPages;

        static Shape of(Object ledger) {
            Shape p = new Shape();
            if (ledger instanceof CustomerLedgerService.CustomerLedger c) {
                p.name = c.customer().name();
                p.line = c.customer().gstin() == null ? "" : "GSTIN " + c.customer().gstin();
                p.openingAmount = c.openingBalance().amount();
                p.openingSide = c.openingBalance().side();
                p.closingAmount = c.totals().outstanding();
                p.closingSide = c.totals().outstandingSide();
                c.entries().forEach(e -> p.entries.add(new Entry(e.date(), e.docType(), e.docNo(), e.debit(), e.credit(),
                        e.balance(), e.balanceSide())));
                p.totalItems = c.totalItems();
                p.totalPages = c.totalPages();
            } else if (ledger instanceof SupplierLedgerService.SupplierLedger s) {
                p.name = s.supplier().name();
                p.line = s.supplier().gstin() == null ? "" : "GSTIN " + s.supplier().gstin();
                p.openingAmount = s.openingBalance().amount();
                p.openingSide = s.openingBalance().side();
                p.closingAmount = s.totals().outstanding();
                p.closingSide = s.totals().outstandingSide();
                s.entries().forEach(e -> p.entries.add(new Entry(e.date(), e.docType(), e.docNo(), e.debit(), e.credit(),
                        e.balance(), e.balanceSide())));
                p.totalItems = s.totalItems();
                p.totalPages = s.totalPages();
            }
            return p;
        }
    }

    private final CustomerLedgerService customerLedger;
    private final SupplierLedgerService supplierLedger;
    private final PartyContact contacts;
    private final CompanyDirectory companies;
    private final EmailSender email;
    private final WhatsAppSender whatsapp;
    private final StatementStore store;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final StatementProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    StatementService(CustomerLedgerService customerLedger, SupplierLedgerService supplierLedger, PartyContact contacts,
            CompanyDirectory companies, EmailSender email, WhatsAppSender whatsapp, StatementStore store,
            AuditRecorder audit, PermissionChecker permissions, StatementProperties properties,
            PlatformTransactionManager txm, Clock clock) {
        this.customerLedger = customerLedger;
        this.supplierLedger = supplierLedger;
        this.contacts = contacts;
        this.companies = companies;
        this.email = email;
        this.whatsapp = whatsapp;
        this.store = store;
        this.audit = audit;
        this.permissions = permissions;
        this.properties = properties;
        this.tx = new TransactionTemplate(txm);
        this.clock = clock;
    }

    /** The statement as a PDF. Recorded in the audit trail as a download. */
    public File pdf(Kind kind, UUID partyId, LocalDate from, LocalDate to) {
        Built b = tx.execute(s -> build(kind, partyId, from, to));
        String name = b.loaded().partyName();
        tx.executeWithoutResult(s -> audit.record(AuditEvent.of(AuditAction.EXPORT, entity(kind), partyId,
                "Downloaded the account statement of " + name + " for " + StatementPdf.period(from, to))));
        return new File(fileName(kind, name, from, to), b.pdf());
    }

    /** What the page offers: which channels work for this party now, and the last sends. */
    public Channels channels(Kind kind, UUID partyId) {
        permissions.require(CustomerLedgerService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        PartyContact.Contact c = contact(tenantId, kind, partyId);
        boolean mayHistory = permissions.has(SEND);
        List<SendView> history = mayHistory
                ? tx.execute(s -> store.recent(tenantId, partyId, properties.historySize())).stream()
                        .map(StatementService::view).toList()
                : List.of();
        return new Channels(email.enabled() && mayHistory, whatsapp.enabled() && mayHistory,
                c.email() != null && !c.email().isBlank(), c.phone() != null && !c.phone().isBlank(), c.whatsappOptIn(),
                history);
    }

    /** Sends the statement and records the attempt; a channel that is not set up, or has no address, is refused. */
    public SendView send(Kind kind, UUID partyId, SendRequest req) {
        permissions.require(SEND);
        String channel = req.channel() == null ? "" : req.channel().trim().toUpperCase(Locale.ROOT);
        if (!channel.equals("EMAIL") && !channel.equals("WHATSAPP")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "STATEMENT_CHANNEL_INVALID", "Choose email or WhatsApp.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        PartyContact.Contact c = contact(tenantId, kind, partyId);
        if (c.merged()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STATEMENT_PARTY_MERGED",
                    "This party was merged into another. Send the statement from that one.");
        }
        boolean mail = channel.equals("EMAIL");
        if (mail) {
            if (c.email() == null || c.email().isBlank()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "STATEMENT_NO_EMAIL", "This party has no email address on record.");
            }
            if (!email.enabled()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "STATEMENT_CHANNEL_UNAVAILABLE", "Email is not set up for this business yet.");
            }
        } else {
            if (c.phone() == null || c.phone().isBlank()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "STATEMENT_NO_PHONE", "This party has no mobile number on record.");
            }
            if (!c.whatsappOptIn()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "STATEMENT_WHATSAPP_NO_CONSENT",
                        "This party hasn't agreed to WhatsApp messages. Record that in its payment reminders first.");
            }
            if (!whatsapp.enabled()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "STATEMENT_CHANNEL_UNAVAILABLE", "WhatsApp is not set up for this business yet.");
            }
        }
        Built b = tx.execute(s -> build(kind, partyId, req.from(), req.to()));
        Loaded l = b.loaded();
        String period = StatementPdf.period(req.from(), req.to());
        String company = b.company();
        boolean failed = false;
        try {
            if (mail) {
                email.send(new EmailSender.OutgoingEmail(c.email(), "Account statement from " + company,
                        "Dear " + l.partyName() + ",\n\nPlease find attached your account statement for " + period
                                + ". The closing balance is " + properties.currencyLabel() + " " + l.closing()
                                + ".\n\nIf anything looks different from your records, please tell us.\n\n" + company,
                        company, null, List.of(new EmailSender.Attachment(
                                fileName(kind, l.partyName(), req.from(), req.to()), "application/pdf", b.pdf())))
                        .using("ACCOUNT_STATEMENT", EmailSender.values("partyName", l.partyName(), "business", company,
                                "period", period, "closingBalance", properties.currencyLabel() + " " + l.closing())));
            } else {
                whatsapp.send(new WhatsAppSender.OutgoingWhatsApp("+91" + c.phone(), properties.whatsappTemplate(),
                        List.of(l.partyName(), period, properties.currencyLabel() + " " + l.closing()),
                        "Statement for " + period + ", closing " + l.closing())
                        .with(new WhatsAppSender.Document(fileName(kind, l.partyName(), req.from(), req.to()), b.pdf())));
            }
        } catch (RuntimeException e) {
            failed = true;
        }
        String hint = mail ? maskEmail(c.email()) : maskPhone(c.phone());
        String status = failed ? "FAILED" : "SENT";
        String failureCode = failed ? "SEND_FAILED" : null;
        UUID id = Uuids.v7();
        Instant at = clock.instant();
        tx.executeWithoutResult(s -> {
            store.insert(tenantId, id, partyId, channel, req.from(), req.to(), l.closingAmount(), l.closingSide(), hint,
                    status, failureCode, by, at);
            audit.record(AuditEvent.of(AuditAction.SEND, entity(kind), partyId, "Sent the account statement of "
                    + l.partyName() + " for " + period + " by " + (mail ? "email" : "WhatsApp")
                    + (failureCode == null ? "" : " (failed)")));
        });
        if (failed) {
            throw new MarunthagamException(HttpStatus.BAD_GATEWAY, "STATEMENT_SEND_FAILED",
                    "The statement couldn't be sent. Try again in a moment.");
        }
        return new SendView(id, channel, req.from(), req.to(), l.closingAmount(), l.closingSide(), hint, status, at);
    }

    private Built build(Kind kind, UUID partyId, LocalDate from, LocalDate to) {
        Loaded l = kind == Kind.CUSTOMER
                ? load(page -> customerLedger.ledger(partyId, from, to, null, page, 200))
                : load(page -> supplierLedger.ledger(partyId, from, to, null, null, page, 200));
        var regs = companies.registrations();
        var primary = regs.isEmpty() ? null : regs.get(0);
        String company = primary == null ? "Account statement"
                : primary.tradeName() != null && !primary.tradeName().isBlank() ? primary.tradeName() : primary.legalName();
        String line = primary == null || primary.gstin() == null ? "" : "GSTIN " + primary.gstin();
        StatementPdf.Data data = new StatementPdf.Data(company, line, kind == Kind.CUSTOMER ? "Customer" : "Supplier",
                l.partyName(), l.partyLine(), from, to, l.opening(), l.lines(), l.totalDebit(), l.totalCredit(), l.closing(),
                properties.currencyLabel(), LocalDate.now(clock), "Debit", "Credit");
        return new Built(l, StatementPdf.render(data), company);
    }

    private <T> Loaded load(IntFunction<T> pager) {
        T first = pager.apply(0);
        Shape p = Shape.of(first);
        if (p.totalItems > properties.maxEntries()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "STATEMENT_TOO_LONG",
                    "That period has too many entries for one statement. Choose a shorter period.");
        }
        List<StatementPdf.Line> lines = new ArrayList<>();
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (int page = 0; page < p.totalPages; page++) {
            Shape s = page == 0 ? p : Shape.of(pager.apply(page));
            for (Entry e : s.entries) {
                debit = debit.add(new BigDecimal(e.debit()));
                credit = credit.add(new BigDecimal(e.credit()));
                lines.add(new StatementPdf.Line(e.date(), doc(e.docType(), e.docNo()), cell(e.debit()), cell(e.credit()),
                        signed(e.balance(), e.side())));
            }
        }
        return new Loaded(p.name, p.line, signed(p.openingAmount, p.openingSide), lines, money(debit), money(credit),
                signed(p.closingAmount, p.closingSide), p.closingAmount, p.closingSide);
    }

    private PartyContact.Contact contact(UUID tenantId, Kind kind, UUID partyId) {
        PartyContact.Contact c = contacts.find(tenantId, partyId).orElseThrow(() -> notFound(kind));
        boolean supplier = "SUPPLIER".equals(c.type());
        if (supplier != (kind == Kind.SUPPLIER)) {
            throw notFound(kind);
        }
        return c;
    }

    private static MarunthagamException notFound(Kind kind) {
        return kind == Kind.CUSTOMER
                ? new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.")
                : new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
    }

    private static AuditEntity entity(Kind kind) {
        return kind == Kind.CUSTOMER ? AuditEntity.CUSTOMER : AuditEntity.SUPPLIER;
    }

    private static SendView view(StatementStore.Send s) {
        return new SendView(s.id(), s.channel(), s.from(), s.to(), s.closingAmount(), s.closingSide(), s.recipientHint(),
                s.status(), s.sentAt());
    }

    private static String doc(String type, String no) {
        String label = switch (type == null ? "" : type) {
            case "SALES_INVOICE" -> "Invoice";
            case "CREDIT_NOTE" -> "Credit note";
            case "INTEREST_NOTE" -> "Interest note";
            case "CONTRA" -> "Contra";
            case "RECEIPT" -> "Receipt";
            case "PURCHASE_INVOICE" -> "Bill";
            case "DEBIT_NOTE" -> "Debit note";
            case "PAYMENT" -> "Payment";
            default -> type == null ? "" : type.replace('_', ' ').toLowerCase(Locale.ROOT);
        };
        return no == null ? label : label + " " + no;
    }

    private static String cell(String v) {
        return new BigDecimal(v).signum() == 0 ? "" : money(new BigDecimal(v));
    }

    private static String signed(String amount, String side) {
        String m = money(new BigDecimal(amount));
        return "NIL".equals(side) ? m : m + ("DR".equals(side) ? " Dr" : " Cr");
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String fileName(Kind kind, String name, LocalDate from, LocalDate to) {
        String safe = name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return "statement-" + (safe.isEmpty() ? kind.name().toLowerCase(Locale.ROOT) : safe)
                + (from == null ? "" : "-" + from) + (to == null ? "" : "-" + to) + ".pdf";
    }

    static String maskEmail(String e) {
        int at = e.indexOf('@');
        return at <= 1 ? "***" + e.substring(Math.max(at, 0)) : e.charAt(0) + "***" + e.substring(at);
    }

    static String maskPhone(String p) {
        return p.length() <= 4 ? "****" : "******" + p.substring(p.length() - 4);
    }
}
