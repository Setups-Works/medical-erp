package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier;
import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.GstFacts;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyAddress;
import com.setupsworks.marunthagam.modules.party.domain.PartyDetails;
import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.domain.RegistrationType;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyAddressRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyContactRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyLicenceRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyCreatedResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyInputMapper;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.RegistrationTypeRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Add supplier and Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24): creates the party with its contacts,
 * addresses and licences in ONE transaction and records it in the audit trail. The tenant
 * comes from the token only.
 *
 * <p>Rules (the builder's unless a document is named; Prakalya to confirm the ones marked "mine"):
 * <ul>
 * <li>Option lists (type, registration type, rate mode, contact / address / licence kinds, drug licence form) come from
 * the database; a value outside them is {@code PARTY_OPTION_INVALID}.</li>
 * <li>GSTIN: shape, PAN slice and check character (catalogue §2.1, {@code Gstin}); its first two digits must be a GST
 * state in force. Whether a registration type needs, allows or forbids a GSTIN is data
 * ({@code party_registration_type.gstin_rule}). The billing address state must equal the GSTIN state.</li>
 * <li>Exactly one primary contact, with a mobile; exactly one billing address (shipping and godown are extra rows).
 * The party's state is the billing state and its phone is the primary contact's mobile.</li>
 * <li>Licences (PTY-19, mine, ⚠ unconfirmed): a drug licence names a form from the list, other kinds have none; FSSAI is
 * 14 digits; valid from is not after valid to; the same licence twice is refused. An expired licence is still
 * accepted (historic or renewal pending): nothing blocks a purchase or a sale here (PTY-04 is not built).</li>
 * <li>Name, GSTIN and code are unique as the {@code party} indexes say (name and GSTIN per party type, code per
 * pharmacy). Retail customers often share names: the unique name per type makes the second one an error (mine; flagged).</li>
 * <li>An empty code takes the next one of the party type's own counter ({@code SUP-000001}, {@code CUS-…}, {@code RET-…}).</li>
 * <li>No Idempotency-Key: a repeated request is stopped by the unique name.</li>
 * </ul>
 */
@Service
public class PartyAddService {

    /** Option lists that {@code kind} comes from, per party type family. */
    static final String SUPPLIER_TYPES = "vendor_type";
    static final String CUSTOMER_TYPES = "customer_type";
    static final String RETAILER_KIND = "RETAILER";
    static final String DOCTOR_KIND = "DOCTOR";
    static final String DRUG = "DRUG";
    static final String FSSAI = "FSSAI";

    private final PartyRepository parties;
    private final ContactPersonRepository contactPeople;
    private final PartyAddressRepository addressBook;
    private final PartyLicenceRepository licenceBook;
    private final RegistrationTypeRepository registrationTypes;
    private final PartyInputMapper inputs;
    private final LookupLists lookups;
    private final TenantFacade tenants;
    private final AuditRecorder audit;
    private final Clock clock;
    private final GstinVerificationService gstins;

    PartyAddService(PartyRepository parties, ContactPersonRepository contactPeople, PartyAddressRepository addressBook,
            PartyLicenceRepository licenceBook, RegistrationTypeRepository registrationTypes, PartyInputMapper inputs,
            LookupLists lookups, TenantFacade tenants, AuditRecorder audit, Clock clock,
            GstinVerificationService gstins) {
        this.parties = parties;
        this.contactPeople = contactPeople;
        this.addressBook = addressBook;
        this.licenceBook = licenceBook;
        this.registrationTypes = registrationTypes;
        this.inputs = inputs;
        this.gstins = gstins;
        this.lookups = lookups;
        this.tenants = tenants;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public PartyCreatedResponse addSupplier(PartyCreateRequest in) {
        return add(in, PartyType.SUPPLIER, SUPPLIER_TYPES, AuditEntity.SUPPLIER, "supplier");
    }

    @Transactional
    public PartyCreatedResponse addCustomer(PartyCreateRequest in) {
        if (DOCTOR_KIND.equals(in.kind())) {
            throw invalid("kind", "Doctors are added on the Doctors page.");
        }
        // A customer of the Retailer type is a RETAILER party (a wholesale customer); the other types are CUSTOMER.
        PartyType type = RETAILER_KIND.equals(in.kind()) ? PartyType.RETAILER : PartyType.CUSTOMER;
        return add(in, type, CUSTOMER_TYPES, AuditEntity.CUSTOMER, "customer");
    }

    private PartyCreatedResponse add(PartyCreateRequest in, PartyType type, String kindList, AuditEntity entity, String noun) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();

        String name = in.name().trim();
        String gstin = blank(in.gstin()) == null ? null : in.gstin().trim().toUpperCase(Locale.ROOT);
        String code = blank(in.code());

        option(kindList, in.kind(), "kind", "Choose the " + noun + " type from the list.");
        RegistrationType registration = registrationTypes.findByCodeAndActiveTrue(in.registrationType()).orElseThrow(
                () -> invalid("registrationType", "Choose the GST registration type from the list."));
        if (in.rateMode() != null) {
            option("rate_tax_mode", in.rateMode(), "rateMode", "Choose how rates are given on their bills.");
        }

        checkGstin(gstin, registration);
        GstinVerifier.GstinDetails portal = gstin == null ? null : portalFacts(gstin, tenantId, userId);
        if (portal != null && "CANCELLED".equals(portal.status())) {
            throw PartyErrors.refused("PARTY_GSTIN_CANCELLED",
                    "The GST portal shows this GSTIN as cancelled, so it can't be saved. Check the GSTIN on the "
                            + "certificate, or save the " + noun + " without one.").setProperty("field", "gstin");
        }
        List<PartyContactRequest> contacts = in.contacts();
        List<PartyAddressRequest> addresses = in.addresses();
        List<PartyLicenceRequest> licences = in.licences() == null ? List.of() : in.licences();
        String primaryMobile = checkContacts(contacts);
        // POS-31: a person with no GSTIN may be saved without any address. A started address is still checked in full.
        boolean noAddress = addresses.isEmpty() && type == PartyType.CUSTOMER && gstin == null;
        PartyAddressRequest billing = noAddress ? null : checkAddresses(addresses, gstin);
        String stateCode = billing == null ? null : billing.stateCode();
        checkLicences(licences);

        boolean supplier = type == PartyType.SUPPLIER;
        if (parties.nameTaken(tenantId, type, name, null)) {
            throw PartyErrors.conflict(supplier ? "PARTY_SUPPLIER_NAME_TAKEN" : "PARTY_CUSTOMER_NAME_TAKEN",
                    "A " + noun + " with this name already exists.").setProperty("field", "name");
        }
        if (gstin != null && parties.existsByTenantIdAndTypeAndGstin(tenantId, type, gstin)) {
            throw PartyErrors.conflict(supplier ? "PARTY_SUPPLIER_GSTIN_TAKEN" : "PARTY_CUSTOMER_GSTIN_TAKEN",
                    "A " + noun + " with this GSTIN already exists.").setProperty("field", "gstin");
        }
        if (code != null && parties.codeTaken(tenantId, code)) {
            throw PartyErrors.conflict("PARTY_CODE_TAKEN", "This code is already used. Pick another.")
                    .setProperty("field", "code");
        }
        if (code == null) {
            code = freeCode(tenantId, type, userId);
        }

        BigDecimal creditLimit = blank(in.creditLimit()) == null ? null : new BigDecimal(in.creditLimit());
        Party unsaved = new Party(tenantId, new PartyDetails(type, in.kind(), code, name, blank(in.printName()),
                registration.getCode(), gstin, stateCode, primaryMobile, in.rateMode(), in.creditDays(), creditLimit),
                userId, now);
        if (portal != null && List.of("ACTIVE", "SUSPENDED").contains(portal.status())) {
            unsaved.recordGst(new GstFacts(portal.status(), portal.legalName(), portal.cancelledOn(), portal.fetchedAt(),
                    portal.source()));
        }
        Party party;
        try {
            Party saved = parties.saveAndFlush(unsaved); // only the returned one is managed
            contactPeople.saveAll(contacts.stream()
                    .map(c -> new ContactPerson(saved, inputs.toDetails(c), userId, now)).toList());
            addressBook.saveAll(addresses.stream()
                    .map(a -> new PartyAddress(saved, inputs.toDetails(a), userId, now)).toList());
            licenceBook.saveAll(licences.stream()
                    .map(l -> new PartyLicence(saved, inputs.toDetails(l), userId, now)).toList());
            parties.flush();
            party = saved;
        } catch (DataIntegrityViolationException e) {
            // Someone took the name, GSTIN or code since the checks above: the unique index is the last line.
            throw PartyErrors.conflict("PARTY_DUPLICATE",
                    "A " + noun + " with this name, GSTIN or code was added a moment ago. Check the list.");
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("type", type.name());
        after.put("kind", in.kind());
        after.put("code", code);
        after.put("name", name);
        after.put("printName", blank(in.printName()));
        after.put("registrationType", registration.getCode());
        after.put("gstin", gstin);
        if (portal != null && !"UNKNOWN".equals(portal.status())) {
            after.put("gstStatus", portal.status());
        }
        after.put("stateCode", stateCode);
        after.put("rateMode", in.rateMode());
        after.put("creditDays", in.creditDays());
        after.put("creditLimit", creditLimit == null ? null : creditLimit.toPlainString());
        // Counts, not the people's phone numbers and addresses: the rows themselves are in the party tables.
        after.put("contacts", contacts.size());
        after.put("addresses", addresses.size());
        after.put("licences", licences.size());
        audit.record(AuditEvent.of(AuditAction.CREATE, entity, party.getId(), "Added " + noun + " " + name).after(after));
        return new PartyCreatedResponse(party.getId(), type.name(), code, name, party.getVersion());
    }

    /**
     * What the GST portal says about this GSTIN (cached 24 h), or null when it can't be asked: the provider is off,
     * slow, rate limited or doesn't know it. Saving a party never depends on the provider (GSTIN_FETCH.md section 1).
     */
    private GstinVerifier.GstinDetails portalFacts(String gstin, UUID tenantId, UUID userId) {
        try {
            return gstins.verify(gstin, tenantId, userId).details();
        } catch (MarunthagamException e) {
            return null;
        }
    }

    /** The counter's next code that no party uses yet (an imported or typed code may already hold the number). */
    private String freeCode(UUID tenantId, PartyType type, UUID userId) {
        String prefix = lookups.options("party_code_prefix").stream().filter(o -> type.name().equals(o.code()))
                .map(LookupLists.LookupItem::label).findFirst().orElseThrow(() ->
                        PartyErrors.refused("PARTY_CODE_SERIES_MISSING", "Couldn't make a code for this party. Type one."));
        for (int attempt = 0; attempt < 1000; attempt++) {
            String next = parties.nextCode(tenantId, type.name(), prefix, userId, clock.instant());
            if (!parties.codeTaken(tenantId, next)) {
                return next;
            }
        }
        throw PartyErrors.conflict("PARTY_CODE_SERIES_BUSY",
                "Couldn't find a free code. Type one.").setProperty("field", "code");
    }

    private void checkGstin(String gstin, RegistrationType registration) {
        if (gstin == null) {
            if (registration.needsGstin()) {
                throw PartyErrors.refused("PARTY_GSTIN_REQUIRED",
                        "A " + registration.getLabel() + " party needs a GSTIN.").setProperty("field", "gstin");
            }
            return;
        }
        if (registration.forbidsGstin()) {
            throw PartyErrors.refused("PARTY_GSTIN_NOT_ALLOWED",
                    "A " + registration.getLabel() + " party has no GSTIN. Clear it or change the registration type.")
                    .setProperty("field", "gstin");
        }
        if (!Gstin.hasValidPan(gstin)) {
            throw gstinProblem("PAN", "Characters 3 to 12 of a GSTIN must be a PAN.");
        }
        if (!Gstin.hasValidCheckCharacter(gstin)) {
            throw gstinProblem("CHECK_CHARACTER", "This GSTIN has a typing mistake: the last character doesn't match.");
        }
        if (!tenants.isActiveState(Gstin.stateCode(gstin))) {
            throw gstinProblem("STATE", "The first two digits of this GSTIN are not a state we support.");
        }
    }

    private static MarunthagamException gstinProblem(String failedCheck, String message) {
        return PartyErrors.refused("PARTY_GSTIN_INVALID", message)
                .setProperty("failedCheck", failedCheck).setProperty("field", "gstin");
    }

    /** One primary contact, with a mobile; every type from the list. Returns the primary contact's mobile. */
    private String checkContacts(List<PartyContactRequest> contacts) {
        String primaryMobile = null;
        int primaries = 0;
        for (int i = 0; i < contacts.size(); i++) {
            PartyContactRequest c = contacts.get(i);
            option("party_contact_type", c.type(), "contacts." + i + ".type", "Choose the contact type from the list.");
            if (ContactPerson.PRIMARY.equals(c.type())) {
                if (++primaries > 1) {
                    throw PartyErrors.refused("PARTY_PRIMARY_CONTACT_DUPLICATE",
                            "Only one contact can be the primary contact.").setProperty("field", "contacts");
                }
                primaryMobile = blank(c.mobile());
                if (primaryMobile == null) {
                    throw PartyErrors.refused("PARTY_CONTACT_MOBILE_REQUIRED",
                            "The primary contact needs a mobile number.").setProperty("field", "contacts." + i + ".mobile");
                }
            }
        }
        if (primaries != 1) {
            throw PartyErrors.refused(primaries == 0 ? "PARTY_PRIMARY_CONTACT_REQUIRED" : "PARTY_PRIMARY_CONTACT_DUPLICATE",
                    primaries == 0 ? "Add one primary contact." : "Only one contact can be the primary contact.")
                    .setProperty("field", "contacts");
        }
        return primaryMobile;
    }

    /** One billing address; every state in force; the billing state matches the GSTIN. Returns the billing address. */
    private PartyAddressRequest checkAddresses(List<PartyAddressRequest> addresses, String gstin) {
        PartyAddressRequest billing = null;
        int billings = 0;
        for (int i = 0; i < addresses.size(); i++) {
            PartyAddressRequest a = addresses.get(i);
            option("party_address_type", a.type(), "addresses." + i + ".type", "Choose the address type from the list.");
            if (!tenants.isActiveState(a.stateCode())) {
                throw PartyErrors.refused("PARTY_STATE_UNKNOWN",
                        "This is not a state we support.").setProperty("field", "addresses." + i + ".stateCode");
            }
            if (PartyAddress.BILLING.equals(a.type())) {
                billings++;
                billing = a;
                if (gstin != null && !a.stateCode().equals(Gstin.stateCode(gstin))) {
                    throw PartyErrors.refused("PARTY_GSTIN_STATE_MISMATCH",
                            "The billing address state doesn't match the GSTIN state.")
                            .setProperty("field", "addresses." + i + ".stateCode");
                }
            }
        }
        if (billings != 1) {
            throw PartyErrors.refused(billings == 0 ? "PARTY_BILLING_ADDRESS_REQUIRED" : "PARTY_BILLING_ADDRESS_DUPLICATE",
                    billings == 0 ? "Add the billing address." : "A party has one billing address.")
                    .setProperty("field", "addresses");
        }
        return billing;
    }

    private void checkLicences(List<PartyLicenceRequest> licences) {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < licences.size(); i++) {
            PartyLicenceRequest l = licences.get(i);
            String at = "licences." + i + ".";
            option("party_licence_kind", l.kind(), at + "kind", "Choose the licence kind from the list.");
            if (DRUG.equals(l.kind())) {
                if (blank(l.form()) == null) {
                    throw invalid(at + "form", "Choose the form of the drug licence.");
                }
                option("drug_licence_form", l.form(), at + "form", "Choose the form from the list.");
            } else if (blank(l.form()) != null) {
                throw invalid(at + "form", "Only a drug licence has a form.");
            }
            String number = l.number().trim();
            if (FSSAI.equals(l.kind()) && !number.matches("^[0-9]{14}$")) {
                throw PartyErrors.refused("PARTY_LICENCE_INVALID",
                        "FSSAI licence numbers have 14 digits.").setProperty("field", at + "number");
            }
            if (l.validFrom() != null && l.validFrom().isAfter(l.validTo())) {
                throw PartyErrors.refused("PARTY_LICENCE_INVALID",
                        "A licence can't start after it ends.").setProperty("field", at + "validTo");
            }
            if (!seen.add(l.kind() + "|" + blank(l.form()) + "|" + number.toLowerCase(Locale.ROOT))) {
                throw PartyErrors.refused("PARTY_LICENCE_DUPLICATE",
                        "This licence is listed twice.").setProperty("field", at + "number");
            }
        }
    }

    private void option(String list, String code, String field, String message) {
        if (code == null || !lookups.contains(list, code)) {
            throw invalid(field, message);
        }
    }

    private static MarunthagamException invalid(String field, String message) {
        return PartyErrors.refused("PARTY_OPTION_INVALID", message)
                .setProperty("field", field);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
