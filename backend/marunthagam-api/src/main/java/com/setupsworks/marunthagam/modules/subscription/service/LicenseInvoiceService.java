package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.platform.api.PrivilegedActions;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseConsoleStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Invoice;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Profile;
import com.setupsworks.marunthagam.common.gst.GstCalculator;
import com.setupsworks.marunthagam.common.gst.PlaceOfSupply;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GST invoices to license buyers (LIC-11, R-36, R-04). The rate, service code and Marunthagam's own details come from the
 * billing profile staff type in; with none in force nothing can be invoiced. A raised invoice is never changed: a full
 * credit note reverses it. The maths is the shared {@code common.gst} calculator's (exclusive price, one line).
 */
@Service
public class LicenseInvoiceService {

    public static final String BILLING = "platform.billing.manage";

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Logger log = LoggerFactory.getLogger(LicenseInvoiceService.class);

    private final LicenseInvoiceStore invoices;
    private final LicenseConsoleStore licenses;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final PrivilegedActions privileged;
    private final EmailSender email;
    private final Clock clock;

    LicenseInvoiceService(LicenseInvoiceStore invoices, LicenseConsoleStore licenses, PlatformAccess access,
            PlatformChangeLog changes, PrivilegedActions privileged, EmailSender email, Clock clock) {
        this.invoices = invoices;
        this.licenses = licenses;
        this.access = access;
        this.changes = changes;
        this.privileged = privileged;
        this.email = email;
        this.clock = clock;
    }

    /** {@code profile} is null until staff have typed Marunthagam's billing details. */
    @Schema(name = "BillingProfileView")
    public record ProfileView(Profile profile) {
    }

    @Schema(name = "LicenseInvoices")
    public record Invoices(List<Invoice> items, boolean ready) {
    }

    public record Raise(BigDecimal amount, String buyerAddress, String buyerStateCode, String buyerGstin) {
    }

    @Transactional(readOnly = true)
    public ProfileView profile() {
        access.require(LicenseConsoleService.VIEW);
        return new ProfileView(invoices.profile(today()).orElse(null));
    }

    /** A new entry, in force from its date; earlier invoices keep what they were raised with. */
    @Transactional
    public ProfileView saveProfile(Profile in) {
        access.require(BILLING);
        String gstin = gstin("gstin", in.gstin());
        if (gstin == null || invoices.stateName(Gstin.stateCode(gstin), today()).isEmpty()) {
            throw bad("gstin", "Enter Marunthagam's 15-character GSTIN.");
        }
        BigDecimal rate = in.gstRate();
        if (rate == null || rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0 || rate.scale() > 2) {
            throw bad("gstRate", "Enter the GST rate as a percentage with up to 2 decimals.");
        }
        String sac = text("sacCode", in.sacCode(), 6, 8, "Enter the 6 to 8 digit service code (SAC).");
        String inv = prefix("invoicePrefix", in.invoicePrefix());
        String cn = prefix("creditPrefix", in.creditPrefix());
        if (!sac.matches("[0-9]+") || inv.equals(cn)) {
            throw bad(sac.matches("[0-9]+") ? "creditPrefix" : "sacCode",
                    "The service code is digits only, and the two prefixes must differ.");
        }
        var profile = new Profile(in.effectiveFrom() == null ? today() : in.effectiveFrom(),
                text("legalName", in.legalName(), 1, 200, "Enter the legal name."),
                text("address", in.address(), 5, 500, "Enter the address."), gstin, sac, rate, inv, cn);
        UUID staff = access.requireUserId();
        invoices.addProfile(Uuids.v7(), profile, staff, clock.instant());
        changes.record("BILLING_PROFILE_SET", staff.toString(),
                "Billing details from " + profile.effectiveFrom() + ": SAC " + sac + ", GST " + rate + "%");
        return new ProfileView(invoices.profile(today()).orElse(null));
    }

    @Transactional(readOnly = true)
    public Invoices list(UUID licenseId) {
        access.require(LicenseConsoleService.VIEW);
        require(licenseId);
        return new Invoices(invoices.byLicense(licenseId), invoices.profile(today()).isPresent());
    }

    @Transactional
    public Invoice raise(UUID licenseId, Raise in, UUID idempotencyKey) {
        access.require(LicenseConsoleService.MANAGE);
        var replay = invoices.byIdempotencyKey(idempotencyKey);
        if (replay.isPresent()) {
            if (!replay.get().licenseId().equals(licenseId)) {
                throw conflict("This request was already used for another license.");
            }
            return replay.get();
        }
        var l = require(licenseId);
        if ("REVOKED".equals(l.status())) {
            throw conflict("A revoked license can't be invoiced.");
        }
        LocalDate today = today();
        Profile p = invoices.profile(today).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT,
                "SUBSCRIPTION_BILLING_NOT_CONFIGURED", "Enter Marunthagam's billing details before raising an invoice."));
        BigDecimal amount = in.amount();
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2
                || amount.precision() - amount.scale() > 12) {
            throw bad("amount", "Enter an amount above zero with up to 2 decimals.");
        }
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        String buyerGstin = in.buyerGstin() == null || in.buyerGstin().isBlank() ? null : gstin("buyerGstin", in.buyerGstin());
        String address = text("buyerAddress", in.buyerAddress(), 5, 500, "Enter the buyer's address.");
        var supply = PlaceOfSupply.determine(Gstin.stateCode(p.gstin()), buyerGstin, in.buyerStateCode());
        String stateName = invoices.stateName(supply.supplyState(), today)
                .orElseThrow(() -> bad("buyerStateCode", "Choose the buyer's state."));
        if (buyerGstin == null && (in.buyerStateCode() == null || in.buyerStateCode().isBlank())) {
            throw bad("buyerStateCode", "Choose the buyer's state.");
        }
        var tax = GstCalculator.line(new GstCalculator.LineInput(amount, BigDecimal.ONE, null, null, p.gstRate()),
                GstCalculator.PriceMode.EXCLUSIVE, supply.intraState(), GstCalculator.SplitRounding.CGST_FIRST);
        String description = ("Marunthagam software license: " + l.planName() + " plan, " + l.startsAt() + " to "
                + l.expiresAt() + ", key ending " + l.keyLast4());
        String fy = financialYear(today);
        var invoice = new Invoice(Uuids.v7(), "INVOICE", number(p.invoicePrefix(), fy, "INVOICE"), fy, today,
                licenseId, l.tenantId(), null, p.legalName(), p.address(), p.gstin(), l.buyerName(), address,
                buyerGstin, supply.supplyState(), stateName, description, p.sacCode(), p.gstRate(), tax.taxable(),
                tax.cgst(), tax.sgst(), tax.igst(), tax.total(), null);
        invoices.insert(invoice, idempotencyKey, access.requireUserId(), clock.instant());
        changes.record("LICENSE_INVOICE", licenseId.toString(),
                "Invoice " + invoice.number() + " to " + invoice.buyerName());
        return invoices.find(invoice.id()).orElseThrow();
    }

    /** Reverses an invoice in full. */
    @Transactional
    public Invoice creditNote(UUID invoiceId, String rawReason, UUID idempotencyKey) {
        access.require(LicenseConsoleService.MANAGE);
        var replay = invoices.byIdempotencyKey(idempotencyKey);
        if (replay.isPresent()) {
            return replay.get();
        }
        Invoice o = invoices.find(invoiceId).filter(i -> "INVOICE".equals(i.kind())).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "SUBSCRIPTION_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        if (invoices.creditFor(invoiceId).isPresent()) {
            throw conflict("This invoice already has a credit note.");
        }
        String reason = text("reason", rawReason, 3, 300, "Give a reason of 3 to 300 characters.");
        privileged.require("LICENSE_CHANGE", o.licenseId(), o.buyerName());
        LocalDate today = today();
        Profile p = invoices.profile(today).orElseThrow(() -> conflict("Marunthagam's billing details are missing."));
        String fy = financialYear(today);
        var note = new Invoice(Uuids.v7(), "CREDIT_NOTE", number(p.creditPrefix(), fy, "CREDIT_NOTE"), fy, today,
                o.licenseId(), o.tenantId(), o.id(), o.supplierName(), o.supplierAddress(), o.supplierGstin(),
                o.buyerName(), o.buyerAddress(), o.buyerGstin(), o.buyerStateCode(), o.buyerStateName(),
                "Credit note against invoice " + o.number() + " dated " + o.issuedOn(), o.sacCode(), o.gstRate(),
                o.taxable(), o.cgst(), o.sgst(), o.igst(), o.total(), reason);
        invoices.insert(note, idempotencyKey, access.requireUserId(), clock.instant());
        changes.record("LICENSE_CREDIT_NOTE", o.licenseId().toString(),
                "Credit note " + note.number() + " for invoice " + o.number());
        return invoices.find(note.id()).orElseThrow();
    }

    /** Sends the figures to the buyer after the invoice has committed; never fails the request. */
    public void emailInvoice(Invoice v) {
        var l = licenses.find(v.licenseId()).orElse(null);
        if (l == null || l.buyerEmail() == null || !email.enabled()) {
            return;
        }
        try {
            email.send(new EmailSender.OutgoingEmail(l.buyerEmail(), "Tax invoice " + v.number(),
                    "Tax invoice " + v.number() + " dated " + v.issuedOn() + "\n\n" + v.supplierName() + "\n"
                            + v.supplierAddress() + "\nGSTIN " + v.supplierGstin() + "\n\nBilled to: " + v.buyerName()
                            + "\n" + v.buyerAddress() + (v.buyerGstin() == null ? "" : "\nGSTIN " + v.buyerGstin())
                            + "\nPlace of supply: " + v.buyerStateName() + " (" + v.buyerStateCode() + ")\n\n"
                            + v.description() + "\nSAC " + v.sacCode() + "\nTaxable value: Rs " + money(v.taxable())
                            + "\nCGST: Rs " + money(v.cgst()) + "\nSGST/UTGST: Rs " + money(v.sgst()) + "\nIGST: Rs "
                            + money(v.igst()) + "\nGST rate: " + v.gstRate() + "%\nTotal: Rs " + money(v.total())
                            + "\nTax payable on reverse charge: No\n")
                    .using("LICENSE_INVOICE", EmailSender.values("invoiceNo", v.number(), "date", v.issuedOn(),
                            "supplier", v.supplierName(), "supplierAddress", v.supplierAddress(), "supplierGstin", v.supplierGstin(),
                            "buyer", v.buyerName(), "buyerAddress", v.buyerAddress(), "buyerGstin", v.buyerGstin(),
                            "placeOfSupply", v.buyerStateName() + " (" + v.buyerStateCode() + ")", "description", v.description(),
                            "sac", v.sacCode(), "taxable", money(v.taxable()), "cgst", money(v.cgst()), "sgst", money(v.sgst()),
                            "igst", money(v.igst()), "gstRate", v.gstRate(), "total", money(v.total()))));
        } catch (RuntimeException e) {
            log.warn("Could not email invoice {}: {}", v.number(), e.getClass().getSimpleName());
        }
    }

    private String number(String prefix, String fy, String kind) {
        int n = invoices.nextNumber(fy, kind);
        String number = prefix + "/" + fy + "/" + String.format(Locale.ROOT, "%05d", n);
        if (number.length() > 16) {
            throw conflict("This year's invoice series is full.");
        }
        return number;
    }

    /** April to March, written 26-27. */
    static String financialYear(LocalDate d) {
        int start = d.getMonthValue() >= Month.APRIL.getValue() ? d.getYear() : d.getYear() - 1;
        return String.format(Locale.ROOT, "%02d-%02d", start % 100, (start + 1) % 100);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private LicenseConsoleStore.Row require(UUID id) {
        return licenses.find(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SUBSCRIPTION_LICENSE_NOT_FOUND", "This license doesn't exist."));
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String gstin(String field, String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!Gstin.hasValidCheckCharacter(v)) {
            throw bad(field, "That GSTIN isn't valid. Check each character.");
        }
        return v;
    }

    private static String prefix(String field, String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!v.matches("[A-Z0-9]{1,4}")) {
            throw bad(field, "A prefix is 1 to 4 letters or digits.");
        }
        return v;
    }

    private static String text(String field, String raw, int min, int max, String message) {
        String v = raw == null ? "" : raw.trim();
        if (v.length() < min || v.length() > max || v.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r')) {
            throw bad(field, message);
        }
        return v;
    }

    private static MarunthagamException bad(String field, String message) {
        return LicenseConsoleService.at(field,
                new MarunthagamException(HttpStatus.BAD_REQUEST, "SUBSCRIPTION_INVOICE_INVALID", message));
    }

    private static MarunthagamException conflict(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_INVOICE_STATE_INVALID", message);
    }
}
