package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Clock;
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
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * Opening balances of suppliers, customers and retailers from a file (PTY-10, /admin/imports?type=opening_balances).
 *
 * <p>Builder's choices, Prakalya to confirm: a row names its party by Code, else by exact Name (case and spaces
 * ignored) within the Type; a name that matches two parties is an error; the amount is above zero with up to 2
 * decimals and the side is Dr (they owe us) or Cr (we owe them); a party that already has an opening balance is an
 * error (change it on its page), so an import never overwrites. Dr = Cr across the books is not checked here: there
 * is no ledger yet.
 */
@Component
class OpeningBalanceImportHandler implements ImportHandler {

    static final String TYPE = "opening_balances";
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Map<String, String> TYPES = Map.of("supplier", "SUPPLIER", "customer", "CUSTOMER",
            "retailer", "RETAILER");

    private final PartyRepository parties;
    private final AuditRecorder audit;
    private final Clock clock;

    OpeningBalanceImportHandler(PartyRepository parties, AuditRecorder audit, Clock clock) {
        this.parties = parties;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String label() {
        return "Opening balances";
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
                new ImportColumn("amount", "Amount", true, "Rupees, above 0, up to 2 decimals.", "12500.50"),
                new ImportColumn("side", "Dr or Cr", true, "Dr: they owe you. Cr: you owe them.", "Cr"));
    }

    @Override
    public List<DuplicateKey> duplicateKeys(ImportRow row) {
        String type = TYPES.get(lower(row.text("partyType")));
        String code = row.text("code");
        String name = row.text("name");
        if (type == null || (code == null && name == null)) {
            return List.of();
        }
        String who = code != null ? "code:" + code.toLowerCase(Locale.ROOT)
                : "name:" + name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return List.of(new DuplicateKey("code", type + ":" + who));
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
        String amount = row.text("amount");
        if (amount == null || !MONEY.matcher(amount).matches() || new BigDecimal(amount).signum() == 0) {
            errors.add(new RowError("amount", "PARTY_OPENING_AMOUNT_INVALID",
                    "Enter an amount above 0 in rupees, with up to 2 decimals."));
        }
        if (side(row) == null) {
            errors.add(new RowError("side", "PARTY_OPENING_SIDE_REQUIRED", "Choose Dr or Cr."));
        }
        if (type != null && (row.text("code") != null || row.text("name") != null)) {
            UUID id = party(row, type);
            if (id == null) {
                errors.add(new RowError(row.text("code") != null ? "code" : "name", "PARTY_OPENING_PARTY_UNKNOWN",
                        "No " + row.text("partyType").toLowerCase(Locale.ROOT)
                                + " matches this. Add the party first, or check the spelling."));
            } else if (parties.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                    .filter(p -> p.getOpeningBalance() != null).isPresent()) {
                errors.add(new RowError(row.text("code") != null ? "code" : "name", "PARTY_OPENING_EXISTS",
                        "This party already has an opening balance. Change it on the party's page."));
            }
        }
        return errors;
    }

    @Override
    public UUID create(ImportRow row) {
        String type = TYPES.get(lower(row.text("partyType")));
        UUID id = party(row, type);
        Party party = id == null ? null
                : parties.findForUpdate(TenantContext.requireTenantId(), id).orElse(null);
        if (party == null) {
            throw new ImportRowRejected(List.of(new RowError("code", "PARTY_OPENING_PARTY_UNKNOWN",
                    "This party no longer exists.")));
        }
        BigDecimal amount = new BigDecimal(row.text("amount"));
        party.changeOpening(amount, side(row), TenantContext.userId().orElse(null), clock.instant());
        parties.saveAndFlush(party);
        audit.record(AuditEvent.of(AuditAction.UPDATE,
                "SUPPLIER".equals(type) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, id,
                "Set the opening balance from an import")
                .after(Map.of("openingBalance", amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                        "openingSide", side(row))));
        return id;
    }

    private UUID party(ImportRow row, String type) {
        return parties.findIdByCodeOrName(TenantContext.requireTenantId(), PartyType.valueOf(type), row.text("code"),
                row.text("name")).orElse(null);
    }

    private static String side(ImportRow row) {
        String s = lower(row.text("side"));
        return "dr".equals(s) ? "DR" : "cr".equals(s) ? "CR" : null;
    }

    private static String lower(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
