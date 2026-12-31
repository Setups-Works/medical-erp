package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.modules.party.domain.OpeningBill;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.OpeningBillRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * Outstanding bills of suppliers, customers and retailers from a file (PLT-16, AUT-10, PLT-26;
 * /admin/imports?type=opening_bills).
 *
 * <p>Builder's choices, Prakalya to confirm: the side follows the party type (a supplier's bill is Cr, we owe them; a
 * customer's or retailer's is Dr, they owe us); the party's opening balance is the sum of its bills, so the ledgers
 * stay right; a party whose opening balance was set by hand or by the opening-balances import is an error (clear that
 * balance first, so the two never add up twice); a bill number repeats neither in the file nor for the party; the bill
 * date is not in the future and the due date is not before it (empty = the bill date). Dates are YYYY-MM-DD or
 * DD/MM/YYYY.
 */
@Component
class OpeningBillImportHandler implements ImportHandler {

    static final String TYPE = "opening_bills";
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter INDIAN = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Map<String, String> SIDES = Map.of("SUPPLIER", "CR", "CUSTOMER", "DR", "RETAILER", "DR");
    private static final Map<String, String> TYPES = Map.of("supplier", "SUPPLIER", "customer", "CUSTOMER",
            "retailer", "RETAILER");

    private final PartyRepository parties;
    private final OpeningBillRepository bills;
    private final AuditRecorder audit;
    private final Clock clock;

    OpeningBillImportHandler(PartyRepository parties, OpeningBillRepository bills, AuditRecorder audit, Clock clock) {
        this.parties = parties;
        this.bills = bills;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String label() {
        return "Outstanding bills";
    }

    /** R-59 (confidence C): off until the owner switches it on in Settings. */
    @Override
    public String requiredSetting() {
        return "imports.opening_ledger_enabled";
    }

    @Override
    public String permission() {
        return PartyTermsService.OPENING_MANAGE;
    }

    @Override
    public List<ImportColumn> columns() {
        return List.of(
                new ImportColumn("partyType", "Type", true, "Supplier, Customer or Retailer.", "Supplier"),
                new ImportColumn("code", "Code", false, "The party's code. Use this or the name.", "SUP001"),
                new ImportColumn("name", "Name", false, "The party's exact name, if there is no code.",
                        "Example Distributors"),
                new ImportColumn("billNo", "Bill number", true, "Up to 40 characters, as on the bill.",
                        "INV/24-25/0123"),
                new ImportColumn("billDate", "Bill date", true, "YYYY-MM-DD or DD/MM/YYYY, not in the future.",
                        "15/03/2026"),
                new ImportColumn("dueDate", "Due date", false, "YYYY-MM-DD or DD/MM/YYYY. Empty: the bill date.",
                        "14/04/2026"),
                new ImportColumn("amount", "Amount", true, "Rupees still unpaid, above 0, up to 2 decimals.",
                        "12500.50"));
    }

    @Override
    public List<DuplicateKey> duplicateKeys(ImportRow row) {
        String type = TYPES.get(lower(row.text("partyType")));
        String code = row.text("code");
        String name = row.text("name");
        String billNo = row.text("billNo");
        if (type == null || billNo == null || (code == null && name == null)) {
            return List.of();
        }
        String who = code != null ? "code:" + code.toLowerCase(Locale.ROOT)
                : "name:" + name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return List.of(new DuplicateKey("billNo", type + ":" + who + ":" + billNo.trim().toLowerCase(Locale.ROOT)));
    }

    @Override
    public List<RowError> validate(ImportRow row) {
        List<RowError> errors = new ArrayList<>();
        String type = TYPES.get(lower(row.text("partyType")));
        if (type == null) {
            errors.add(new RowError("partyType", "PARTY_TYPE_INVALID", "Type must be Supplier, Customer or Retailer."));
        }
        if (row.text("code") == null && row.text("name") == null) {
            errors.add(new RowError("code", "PARTY_OPENING_PARTY_REQUIRED", "Enter the party's code or name."));
        }
        String billNo = row.text("billNo");
        if (billNo == null || billNo.length() > 40 || billNo.chars().anyMatch(Character::isISOControl)) {
            errors.add(new RowError("billNo", "PARTY_OPENING_BILL_NO_INVALID",
                    "Enter the bill number, up to 40 characters."));
        }
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate billDate = date(row.text("billDate"));
        if (billDate == null) {
            errors.add(new RowError("billDate", "PARTY_OPENING_BILL_DATE_INVALID",
                    "Enter the bill date as YYYY-MM-DD or DD/MM/YYYY."));
        } else if (billDate.isAfter(today)) {
            errors.add(new RowError("billDate", "PARTY_OPENING_BILL_DATE_FUTURE",
                    "The bill date cannot be in the future."));
        }
        LocalDate due = dueDate(row, billDate);
        if (row.text("dueDate") != null && due == null) {
            errors.add(new RowError("dueDate", "PARTY_OPENING_DUE_DATE_INVALID",
                    "Enter the due date as YYYY-MM-DD or DD/MM/YYYY."));
        } else if (billDate != null && due != null && due.isBefore(billDate)) {
            errors.add(new RowError("dueDate", "PARTY_OPENING_DUE_BEFORE_BILL",
                    "The due date cannot be before the bill date."));
        }
        String amount = row.text("amount");
        if (amount == null || !MONEY.matcher(amount).matches() || new BigDecimal(amount).signum() == 0) {
            errors.add(new RowError("amount", "PARTY_OPENING_AMOUNT_INVALID",
                    "Enter an amount above 0 in rupees, with up to 2 decimals."));
        }
        if (type != null && (row.text("code") != null || row.text("name") != null)) {
            String field = row.text("code") != null ? "code" : "name";
            UUID id = party(row, type);
            UUID tenantId = TenantContext.requireTenantId();
            if (id == null) {
                errors.add(new RowError(field, "PARTY_OPENING_PARTY_UNKNOWN", "No "
                        + row.text("partyType").toLowerCase(Locale.ROOT)
                        + " matches this. Add the party first, or check the spelling."));
            } else if (parties.findByTenantIdAndId(tenantId, id).filter(this::handBalance).isPresent()) {
                errors.add(new RowError(field, "PARTY_OPENING_EXISTS_NO_BILLS",
                        "This party already has an opening balance that is not made of bills. Clear it first."));
            } else if (billNo != null && bills.billExists(tenantId, id, billNo)) {
                errors.add(new RowError("billNo", "PARTY_OPENING_BILL_EXISTS",
                        "This party already has a bill with this number."));
            }
        }
        return errors;
    }

    @Override
    public UUID create(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        String type = TYPES.get(lower(row.text("partyType")));
        UUID id = party(row, type);
        Party party = id == null ? null : parties.findForUpdate(tenantId, id).orElse(null);
        if (party == null) {
            throw new ImportRowRejected(List.of(new RowError("code", "PARTY_OPENING_PARTY_UNKNOWN",
                    "This party no longer exists.")));
        }
        if (handBalance(party)) {
            throw new ImportRowRejected(List.of(new RowError("code", "PARTY_OPENING_EXISTS_NO_BILLS",
                    "This party already has an opening balance that is not made of bills. Clear it first.")));
        }
        if (bills.billExists(tenantId, id, row.text("billNo"))) {
            throw new ImportRowRejected(List.of(new RowError("billNo", "PARTY_OPENING_BILL_EXISTS",
                    "This party already has a bill with this number.")));
        }
        LocalDate billDate = date(row.text("billDate"));
        BigDecimal amount = new BigDecimal(row.text("amount"));
        String side = SIDES.get(type);
        if (party.getOpeningSide() != null && !side.equals(party.getOpeningSide())) {
            throw new ImportRowRejected(List.of(new RowError("code", "PARTY_OPENING_EXISTS_NO_BILLS",
                    "This party's opening balance is on the other side. Clear it first.")));
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        party.addOpeningBill(amount, side, by, now);
        parties.saveAndFlush(party);
        bills.saveAndFlush(new OpeningBill(party, row.text("billNo"), billDate, dueDate(row, billDate), amount, side,
                by, now));
        audit.record(AuditEvent.of(AuditAction.UPDATE,
                "SUPPLIER".equals(type) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, id,
                "Added an outstanding bill from an import")
                .after(Map.of("billNo", row.text("billNo"), "amount",
                        amount.setScale(2, RoundingMode.HALF_UP).toPlainString(), "side", side)));
        return id;
    }

    /** An opening balance that was typed or imported as a total: bills cannot be added on top of it. */
    private boolean handBalance(Party party) {
        return party.getOpeningBalance() != null
                && !bills.existsByTenantIdAndPartyId(party.getTenantId(), party.getId());
    }

    private UUID party(ImportRow row, String type) {
        return parties.findIdByCodeOrName(TenantContext.requireTenantId(), PartyType.valueOf(type), row.text("code"),
                row.text("name")).orElse(null);
    }

    private static LocalDate dueDate(ImportRow row, LocalDate billDate) {
        return row.text("dueDate") == null ? billDate : date(row.text("dueDate"));
    }

    private static LocalDate date(String s) {
        if (s == null) {
            return null;
        }
        for (DateTimeFormatter f : List.of(ISO, INDIAN)) {
            try {
                return LocalDate.parse(s.trim(), f);
            } catch (DateTimeParseException e) {
                // try the next layout
            }
        }
        return null;
    }

    private static String lower(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
