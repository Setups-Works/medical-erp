package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.GstFacts;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyAddress;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.dto.request.CustomerContactRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyAddressRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerPageResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerSaleCheckResponse;
import com.setupsworks.marunthagam.modules.party.mapper.CustomerMapper;
import com.setupsworks.marunthagam.modules.party.mapper.PartyInputMapper;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartySpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Retail customers and wholesale retailers together (PTY-02, PTY-03): the list, the details, what the counter must know
 * before a sale (PTY-15) and corrections from the counter (POS-31). Suppliers and doctors never show.
 * {@link PartyAddService} adds a customer.
 */
@Service
public class CustomerService {

    private static final Set<PartyType> CUSTOMERS = Set.of(PartyType.CUSTOMER, PartyType.RETAILER);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int PERSON_LENGTH = 100;

    private final PartyRepository parties;
    private final ContactPersonRepository contacts;
    private final PartyAddressRepository addresses;
    private final PartyProfile profile;
    private final CustomerMapper mapper;
    private final PartyInputMapper inputs;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerService(PartyRepository parties, ContactPersonRepository contacts, PartyAddressRepository addresses,
            PartyProfile profile, CustomerMapper mapper, PartyInputMapper inputs, TenantFacade tenants,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.parties = parties;
        this.contacts = contacts;
        this.addresses = addresses;
        this.profile = profile;
        this.mapper = mapper;
        this.inputs = inputs;
        this.tenants = tenants;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code type}: CUSTOMER or RETAILER in any case; blank for both. */
    @Transactional(readOnly = true)
    public CustomerPageResponse list(String q, String type, Boolean active, int page, int size) {
        String term = PartySearch.term(q);
        Page<Party> found = parties.findAll(PartySpecifications.matching(TenantContext.requireTenantId(), types(type),
                term, active), Paging.at(page, size));
        return new CustomerPageResponse(found.map(mapper::toSummary).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public CustomerDetailResponse get(UUID id) {
        return detail(parties.findCustomer(TenantContext.requireTenantId(), id)
                .orElseThrow(PartyErrors::customerNotFound));
    }

    /**
     * A GSTIN the GST portal last showed as cancelled or suspended is flagged, never blocked: the buyer may still be sold
     * to, and the invoice's tax treatment is the accountant's call.
     */
    @Transactional(readOnly = true)
    public CustomerSaleCheckResponse saleCheck(UUID id) {
        Party customer = parties.findCustomer(TenantContext.requireTenantId(), id)
                .orElseThrow(PartyErrors::customerNotFound);
        GstFacts gst = customer.getGst();
        String status = gst == null ? null : gst.status();
        LocalDate on = gst == null || gst.checkedAt() == null ? null : LocalDate.ofInstant(gst.checkedAt(), INDIA);
        String warning = status == null || "ACTIVE".equals(status) ? null
                : "The GST portal showed this customer's GSTIN as " + status.toLowerCase(Locale.ROOT)
                        + " when it was checked on " + on
                        + ". Check the GSTIN before you bill them on a tax invoice.";
        return new CustomerSaleCheckResponse(customer.getId(), customer.getName(), status, on, warning);
    }

    /**
     * Name, mobile and billing address. GST, licences and credit stay on their own pages; bills already made keep the
     * details they were printed with. Whoever may add a customer may correct one; the answer is the customer's details,
     * so seeing customers is needed too.
     */
    @Transactional
    public CustomerDetailResponse changeContact(UUID id, CustomerContactRequest in, long version) {
        permissions.require(PartyPermissions.CUSTOMER_VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Party customer = parties.findForUpdate(tenantId, id).filter(Party::isCustomer)
                .orElseThrow(PartyErrors::customerNotFound);
        if (customer.isMerged()) {
            throw PartyErrors.merged();
        }
        String name = in.name().trim();
        if (parties.nameTaken(tenantId, customer.getType(), name, id)) {
            throw PartyErrors.conflict("PARTY_CUSTOMER_NAME_TAKEN", "A customer with this name already exists.")
                    .setProperty("field", "name");
        }
        PartyAddressRequest address = in.address();
        if (address != null) {
            checkState(address.stateCode(), customer.getGstin());
        }
        PartyAccess.requireVersion(customer, version);
        String oldName = customer.getName();
        String oldPhone = customer.getPhone();
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        customer.changeContact(name, in.mobile(), address == null ? null : address.stateCode(), by, now);
        try {
            parties.saveAndFlush(customer);
        } catch (DataIntegrityViolationException e) {
            throw PartyErrors.conflict("PARTY_DUPLICATE",
                    "A customer with this name was added a moment ago. Check the list.");
        }
        savePrimaryContact(customer, oldName, by, now);
        if (address != null) {
            saveBillingAddress(customer, address, by, now);
        }
        // What changed, not the phone number or the address: those rows are in the party tables.
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("mobileChanged", !in.mobile().equals(oldPhone));
        after.put("addressChanged", address != null);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER, id, "Changed customer " + name)
                .before(Map.of("name", oldName)).after(after));
        return detail(customer);
    }

    /** The primary contact follows the customer's own name; another person's name on it stays. */
    private void savePrimaryContact(Party customer, String oldName, UUID by, Instant now) {
        String person = person(customer.getName());
        ContactPerson primary = contacts.findPrimary(customer.getTenantId(), customer.getId()).orElse(null);
        if (primary == null) {
            contacts.saveAndFlush(new ContactPerson(customer, new ContactPerson.Details(ContactPerson.PRIMARY, person,
                    null, null, customer.getPhone(), null), by, now));
            return;
        }
        boolean own = primary.getPerson().equals(person(oldName));
        primary.change(own ? person : primary.getPerson(), customer.getPhone(), by, now);
        contacts.saveAndFlush(primary);
    }

    private void saveBillingAddress(Party customer, PartyAddressRequest address, UUID by, Instant now) {
        PartyAddress.Details place = inputs.toDetails(address);
        PartyAddress billing = addresses.findBilling(customer.getTenantId(), customer.getId()).orElse(null);
        if (billing == null) {
            billing = new PartyAddress(customer, new PartyAddress.Details(PartyAddress.BILLING, null, place.line1(),
                    place.line2(), place.pincode(), place.stateCode(), place.district(), place.city()), by, now);
        } else {
            billing.move(place, by, now);
        }
        addresses.saveAndFlush(billing);
    }

    private void checkState(String state, String gstin) {
        if (!tenants.isActiveState(state)) {
            throw PartyErrors.refused("PARTY_STATE_UNKNOWN", "This is not a state we support.")
                    .setProperty("field", "address.stateCode");
        }
        if (gstin != null && !gstin.startsWith(state)) {
            throw PartyErrors.refused("PARTY_GSTIN_STATE_MISMATCH",
                    "The billing address state doesn't match the GSTIN state.").setProperty("field", "address.stateCode");
        }
    }

    private CustomerDetailResponse detail(Party party) {
        String state = party.getStateCode() == null ? null : tenants.stateName(party.getStateCode()).orElse(null);
        Party replacement = party.isMerged()
                ? parties.findByTenantIdAndId(party.getTenantId(), party.getMergedIntoId()).orElse(null) : null;
        return mapper.toDetail(party, state, profile.of(party), replacement);
    }

    private static Set<PartyType> types(String type) {
        if (type == null || type.isBlank()) {
            return CUSTOMERS;
        }
        return CUSTOMERS.stream().filter(t -> t.name().equalsIgnoreCase(type.trim())).findFirst().map(Set::of)
                .orElseThrow(() -> PartyErrors.invalid("PARTY_TYPE_INVALID", "Choose customers or retailers."));
    }

    private static String person(String name) {
        return name.length() > PERSON_LENGTH ? name.substring(0, PERSON_LENGTH) : name;
    }
}
