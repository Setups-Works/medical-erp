package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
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
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * Ledger accounts with their opening balances from a file (PLT-26, AUT-10, /admin/imports?type=ledger_openings): the
 * cash, bank, stock, capital and other accounts that are not suppliers or customers. Each row creates an account.
 *
 * <p>Builder's choices, Prakalya to confirm: the code and the name are each unique in the business (an import never
 * changes an account that exists); the group is one of the {@code ledger_kind} options, by code or label; the amount
 * is above 0 with up to 2 decimals and the side is Dr or Cr. The group list is configuration, not code.
 */
@Component
class LedgerOpeningImportHandler implements ImportHandler {

    static final String TYPE = "ledger_openings";
    static final String PERMISSION = "accounting.opening.manage";
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/-]{0,19}$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");

    private final LedgerAccountRepository ledgers;
    private final LookupLists lists;
    private final AuditRecorder audit;
    private final Clock clock;

    LedgerOpeningImportHandler(LedgerAccountRepository ledgers, LookupLists lists, AuditRecorder audit, Clock clock) {
        this.ledgers = ledgers;
        this.lists = lists;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String label() {
        return "Ledger opening balances";
    }

    /** R-59 (confidence C): off until the owner switches it on in Settings. */
    @Override
    public String requiredSetting() {
        return "imports.opening_ledger_enabled";
    }

    @Override
    public String permission() {
        return PERMISSION;
    }

    @Override
    public List<ImportColumn> columns() {
        return List.of(
                new ImportColumn("code", "Code", true, "Up to 20 letters, digits or . _ / -.", "CASH"),
                new ImportColumn("name", "Name", true, "The account's name, up to 120 characters.", "Cash in hand"),
                new ImportColumn("kind", "Group", true, "Asset, Liability, Capital and reserves, Income or Expense.",
                        "Asset"),
                new ImportColumn("amount", "Amount", true, "Rupees, above 0, up to 2 decimals.", "25000.00"),
                new ImportColumn("side", "Dr or Cr", true, "Dr: debit balance. Cr: credit balance.", "Dr"));
    }

    @Override
    public List<DuplicateKey> duplicateKeys(ImportRow row) {
        List<DuplicateKey> keys = new ArrayList<>();
        if (row.text("code") != null) {
            keys.add(new DuplicateKey("code", row.text("code").toLowerCase(Locale.ROOT)));
        }
        if (row.text("name") != null) {
            keys.add(new DuplicateKey("name", row.text("name").trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT)));
        }
        return keys;
    }

    @Override
    public List<RowError> validate(ImportRow row) {
        List<RowError> errors = new ArrayList<>();
        UUID tenantId = TenantContext.requireTenantId();
        String code = row.text("code");
        if (code == null || !CODE.matcher(code).matches()) {
            errors.add(new RowError("code", "ACCOUNTING_LEDGER_CODE_INVALID",
                    "Enter a code of up to 20 letters, digits or . _ / - ."));
        } else if (system(tenantId, row) == null && ledgers.codeTaken(tenantId, code)) {
            errors.add(new RowError("code", "ACCOUNTING_LEDGER_CODE_TAKEN", "An account with this code already exists."));
        }
        String name = row.text("name");
        if (name == null || name.length() > 120 || name.chars().anyMatch(Character::isISOControl)) {
            errors.add(new RowError("name", "ACCOUNTING_LEDGER_NAME_INVALID",
                    "Enter the account's name, up to 120 characters."));
        } else if (system(tenantId, row) == null && ledgers.nameTaken(tenantId, name, null)) {
            errors.add(new RowError("name", "ACCOUNTING_LEDGER_NAME_TAKEN", "An account with this name already exists."));
        }
        if (kindCode(row) == null) {
            errors.add(new RowError("kind", "ACCOUNTING_LEDGER_KIND_UNKNOWN",
                    "Choose Asset, Liability, Capital and reserves, Income or Expense."));
        }
        String amount = row.text("amount");
        if (amount == null || !MONEY.matcher(amount).matches() || new BigDecimal(amount).signum() == 0) {
            errors.add(new RowError("amount", "ACCOUNTING_LEDGER_AMOUNT_INVALID",
                    "Enter an amount above 0 in rupees, with up to 2 decimals."));
        }
        if (side(row) == null) {
            errors.add(new RowError("side", "ACCOUNTING_LEDGER_SIDE_REQUIRED", "Choose Dr or Cr."));
        }
        return errors;
    }

    @Override
    public UUID create(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID seeded = system(tenantId, row);
        if (seeded == null && (ledgers.codeTaken(tenantId, row.text("code"))
                || ledgers.nameTaken(tenantId, row.text("name"), null))) {
            throw new ImportRowRejected(List.of(new RowError("code", "ACCOUNTING_LEDGER_CODE_TAKEN",
                    "An account with this code or name was added meanwhile.")));
        }
        BigDecimal amount = new BigDecimal(row.text("amount"));
        UUID by = TenantContext.userId().orElse(null);
        LedgerAccount ledger = seeded != null ? ledgers.findForUpdate(tenantId, seeded).orElseThrow()
                : LedgerAccount.own(tenantId, row.text("code"), SearchText.tidy(row.text("name")), kindCode(row), null,
                        by, clock.instant());
        ledger.setOpening(amount, side(row), by, clock.instant());
        UUID id = ledgers.saveAndFlush(ledger).getId();
        audit.record(AuditEvent.of(seeded == null ? AuditAction.CREATE : AuditAction.UPDATE, AuditEntity.LEDGER_ACCOUNT, id,
                "Recorded a ledger account's opening balance from an import")
                .after(java.util.Map.of("code", row.text("code"), "amount",
                        amount.setScale(2, RoundingMode.HALF_UP).toPlainString(), "side", side(row))));
        return id;
    }

    /** The default-chart ledger this row names, if its opening is still to be recorded; else null. */
    private UUID system(UUID tenantId, ImportRow row) {
        String kind = kindCode(row);

        if (kind == null || row.text("code") == null || row.text("name") == null) {
            return null;
        }
        List<UUID> found = ledgers.findSeededWithoutOpening(tenantId, row.text("code"),
                SearchText.tidy(row.text("name")), kind);
        return found.size() == 1 ? found.getFirst() : null;
    }

    /** The option code for a group given as its code or its label (any case), else null. */
    private String kindCode(ImportRow row) {
        if (row.text("kind") == null) {
            return null;
        }
        String text = row.text("kind").trim();
        return lists.options("ledger_kind").stream()
                .filter(o -> o.code().equalsIgnoreCase(text) || o.label().equalsIgnoreCase(text))
                .map(LookupItem::code).findFirst().orElse(null);
    }

    private static String side(ImportRow row) {
        String s = row.text("side") == null ? "" : row.text("side").trim().toLowerCase(Locale.ROOT);
        return "dr".equals(s) ? "DR" : "cr".equals(s) ? "CR" : null;
    }
}
