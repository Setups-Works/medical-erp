package com.setupsworks.marunthagam.modules.party.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.modules.party.domain.CustomerFieldRules;
import com.setupsworks.marunthagam.modules.party.domain.PartyDetails;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * The customer import (PLT-16, ADM-06, /admin/imports?type=customers): what a row of the file must satisfy and how it
 * becomes a customer or retailer. The field rules are {@link CustomerFieldRules}, which mirror the {@code party} constraints.
 *
 * <p>Builder's choices, Prakalya to confirm (marked "⚠" where they decide something):
 * <ul>
 * <li>⚠ Required column: only the name. A customer without GSTIN is normal (walk-in, unregistered); a retailer
 * (wholesale customer) may also have none here, no "GSTIN required" rule is invented.</li>
 * <li>⚠ Type column: Customer or Retailer (any case); empty means Customer; anything else is a row error.</li>
 * <li>⚠ GSTIN is checked for shape and check character; when given, its first two digits must be an active GST state,
 * and a State code column, if filled, must agree with them. With a GSTIN the state is taken from it.</li>
 * <li>⚠ Duplicate: the same name (case and spaces ignored) or GSTIN among the pharmacy's parties of the SAME type
 * (a Customer and a Retailer may share a name), or the same code among all parties, against the database and
 * against earlier rows of the file. No update mode: a duplicate row is an error. Retail customers often share names
 * (two "Ramesh Kumar"); the table's unique name per type makes that an error here, and this import does not change
 * that rule.</li>
 * <li>⚠ Credit days is a whole number 0 to 9999; empty means "not set". Address, contacts, drug licence numbers,
 * credit limit, price list, route, salesman, age / gender, allergies and opening balance are not columns: they need
 * their own tables or columns (Add customer page, P6).</li>
 * <li>⚠ Customers are created Active, as the form will.</li>
 * </ul>
 */
@Component
class CustomerImportHandler implements ImportHandler {

    static final String TYPE = "customers";
    static final String TYPE_MESSAGE = "Type must be Customer or Retailer.";
    static final String PERMISSION = PartyPermissions.CUSTOMER_CREATE;

    private final PartyRepository parties;
    private final PartyCreateService creator;
    private final TenantFacade tenants;
    private final Validator validator;

    CustomerImportHandler(PartyRepository parties, PartyCreateService creator, TenantFacade tenants,
            Validator validator) {
        this.parties = parties;
        this.creator = creator;
        this.tenants = tenants;
        this.validator = validator;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String label() {
        return "Customers";
    }

    @Override
    public String permission() {
        return PERMISSION;
    }

    @Override
    public List<ImportColumn> columns() {
        return List.of(
                new ImportColumn("name", "Customer name", true,
                        "The customer's or retailer's name. Up to 200 characters; must be new for its type.",
                        "Example Customer"),
                new ImportColumn("code", "Code", false,
                        "Your own customer code. Letters, digits, / _ - only; must be new.", "CUS001"),
                new ImportColumn("printName", "Print name", false, "Shown on documents if different from the name.", ""),
                new ImportColumn("type", "Type", false,
                        "Customer (retail) or Retailer (wholesale customer). Empty means Customer.", "Customer"),
                new ImportColumn("gstin", "GSTIN", false,
                        "15 characters. Leave empty for an unregistered customer.", "33ABCDE1234F1Z5"),
                new ImportColumn("stateCode", "State code", false,
                        "2 digit GST state code, for example 33. Taken from the GSTIN when that is given.", "33"),
                new ImportColumn("phone", "Phone", false, "10 digit mobile number starting with 6 to 9.",
                        "9876543210"),
                new ImportColumn("creditDays", "Credit days", false, "Days of credit given. 0 or more.", "0"));
    }

    @Override
    public List<DuplicateKey> duplicateKeys(ImportRow row) {
        List<DuplicateKey> keys = new ArrayList<>();
        // Name and GSTIN are unique per party type, so the type is part of the key (as in the database).
        String type = partyType(row.text("type"));
        String name = row.text("name");
        if (type != null && name != null) {
            keys.add(new DuplicateKey("name",
                    "name:" + type + ":" + name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT)));
        }
        String gstin = row.text("gstin");
        if (type != null && gstin != null) {
            keys.add(new DuplicateKey("gstin", "gstin:" + type + ":" + gstin.toUpperCase(Locale.ROOT)));
        }
        String code = row.text("code");
        if (code != null) {
            keys.add(new DuplicateKey("code", "code:" + code.toLowerCase(Locale.ROOT)));
        }
        return keys;
    }

    @Override
    public List<RowError> validate(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        List<RowError> errors = new ArrayList<>();
        CustomerFieldRules.Fields f = fields(row);
        String type = partyType(row.text("type"));
        if (type == null) {
            errors.add(new RowError("type", "PARTY_TYPE_INVALID", TYPE_MESSAGE));
        }

        List<ConstraintViolation<CustomerFieldRules.Fields>> violations = new ArrayList<>(validator.validate(f));
        violations.sort(Comparator.comparing(v -> v.getPropertyPath().toString()));
        Set<String> bad = new HashSet<>();
        for (ConstraintViolation<CustomerFieldRules.Fields> v : violations) {
            String field = v.getPropertyPath().toString();
            bad.add(field);
            errors.add(new RowError(field, constraintCode(v), v.getMessage()));
        }

        if (f.gstin() != null && !bad.contains("gstin")) {
            if (!Gstin.hasValidCheckCharacter(f.gstin())) {
                errors.add(new RowError("gstin", "PARTY_GSTIN_CHECK_FAILED",
                        "This GSTIN doesn't look right. Check the last character."));
                bad.add("gstin");
            } else if (!tenants.isActiveState(Gstin.stateCode(f.gstin()))) {
                errors.add(new RowError("gstin", "PARTY_GSTIN_STATE_UNKNOWN",
                        "The first two digits of this GSTIN are not a state we support."));
                bad.add("gstin");
            } else if (f.stateCode() != null && !bad.contains("stateCode")
                    && !f.stateCode().equals(Gstin.stateCode(f.gstin()))) {
                errors.add(new RowError("stateCode", "PARTY_STATE_GSTIN_MISMATCH",
                        "State code doesn't match the GSTIN. Leave it empty to take it from the GSTIN."));
            }
        } else if (f.gstin() == null && f.stateCode() != null && !bad.contains("stateCode")
                && !tenants.isActiveState(f.stateCode())) {
            errors.add(new RowError("stateCode", "PARTY_STATE_UNKNOWN", "This is not a state code we support."));
        }

        if (type != null && f.name() != null && !bad.contains("name")
                && parties.nameTaken(tenantId, PartyType.valueOf(type), f.name(), null)) {
            errors.add(new RowError("name", "PARTY_CUSTOMER_NAME_TAKEN", CustomerFieldRules.NAME_TAKEN_MESSAGE));
        }
        if (type != null && f.gstin() != null && !bad.contains("gstin")
                && parties.existsByTenantIdAndTypeAndGstin(tenantId, PartyType.valueOf(type), f.gstin())) {
            errors.add(new RowError("gstin", "PARTY_CUSTOMER_GSTIN_TAKEN", CustomerFieldRules.GSTIN_TAKEN_MESSAGE));
        }
        if (f.code() != null && !bad.contains("code") && parties.codeTaken(tenantId, f.code())) {
            errors.add(new RowError("code", "PARTY_CODE_TAKEN", CustomerFieldRules.CODE_TAKEN_MESSAGE));
        }
        return errors;
    }

    @Override
    public UUID create(ImportRow row) {
        CustomerFieldRules.Fields f = fields(row);
        String state = f.gstin() != null ? Gstin.stateCode(f.gstin()) : f.stateCode();
        PartyDetails details = new PartyDetails(PartyType.valueOf(partyType(row.text("type"))), null, f.code(), f.name(),
                f.printName(), null, f.gstin(), state, f.phone(), null,
                f.creditDays() == null ? null : Integer.valueOf(f.creditDays()), null);
        try {
            return creator.create(details);
        } catch (DataIntegrityViolationException e) {
            // Another row or user took the name, GSTIN or code since the check: the unique index is the last line.
            throw new ImportRowRejected(List.of(new RowError("name", "PARTY_CUSTOMER_DUPLICATE",
                    "A customer with this name, GSTIN or code was added meanwhile.")));
        }
    }

    private static CustomerFieldRules.Fields fields(ImportRow r) {
        String gstin = r.text("gstin");
        return new CustomerFieldRules.Fields(r.text("code"), r.text("name"), r.text("printName"),
                gstin == null ? null : gstin.toUpperCase(Locale.ROOT), r.text("stateCode"), r.text("phone"),
                r.text("creditDays"));
    }

    /** CUSTOMER or RETAILER from the Type cell (any case); empty means CUSTOMER; anything else null (an error). */
    private static String partyType(String cell) {
        if (cell == null || "customer".equalsIgnoreCase(cell)) {
            return "CUSTOMER";
        }
        return "retailer".equalsIgnoreCase(cell) ? "RETAILER" : null;
    }

    private static String constraintCode(ConstraintViolation<?> v) {
        String simple = v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        return simple.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }
}
