package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.domain.PartyInput;
import com.setupsworks.marunthagam.modules.party.repository.CustomerQueries;
import com.setupsworks.marunthagam.modules.party.repository.CustomerStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyMasterStore;
import com.setupsworks.marunthagam.modules.party.service.CustomerDetailService.CustomerDetail;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Corrects a customer's name, mobile and billing address from the counter (POS-31). GST, licences and credit stay on
 * their own pages. Bills already made keep the details they were printed with. Whoever may add a customer may correct one.
 */
@Service
public class CustomerContactService {

    private final CustomerQueries queries;
    private final CustomerStore customers;
    private final PartyMasterStore master;
    private final CustomerDetailService details;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerContactService(CustomerQueries queries, CustomerStore customers, PartyMasterStore master,
            CustomerDetailService details, TenantFacade tenants, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.queries = queries;
        this.customers = customers;
        this.master = master;
        this.details = details;
        this.tenants = tenants;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code address} null leaves the billing address as it is. */
    @Transactional
    public CustomerDetail change(UUID id, String newName, String mobile, PartyInput.Address address, long version) {
        permissions.require(PartyAddService.CUSTOMER_CREATE);
        CustomerDetail found = details.get(id);
        if (found.mergedIntoId() != null) {
            throw PartyMergeService.merged();
        }
        UUID tenantId = TenantContext.requireTenantId();
        CustomerQueries.Row before = queries.findById(tenantId, id).orElseThrow().row();
        String name = newName.trim();
        if (customers.nameTakenByAnother(tenantId, before.type(), name, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_CUSTOMER_NAME_TAKEN",
                    "A customer with this name already exists.").setProperty("field", "name");
        }
        if (address != null) {
            checkState(address.stateCode(), before.gstin());
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        try {
            if (!master.changeContact(tenantId, id, name, mobile, address == null ? null : address.stateCode(), version,
                    userId, now)) {
                throw CustomerGroupService.conflict();
            }
        } catch (DataIntegrityViolationException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_DUPLICATE",
                    "A customer with this name was added a moment ago. Check the list.");
        }
        master.savePrimaryContact(tenantId, id, before.name(), name, mobile, userId, now);
        if (address != null) {
            master.saveBillingAddress(tenantId, id, new PartyMasterStore.NewAddress(PartyAddService.BILLING, null,
                    address.line1().trim(), blank(address.line2()), address.pincode(), address.stateCode(),
                    blank(address.district()), address.city().trim()), userId, now);
        }
        // What changed, not the phone number or the address: those rows are in the party tables.
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("mobileChanged", !mobile.equals(before.phone()));
        after.put("addressChanged", address != null);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER, id, "Changed customer " + name)
                .before(Map.of("name", before.name())).after(after));
        return details.get(id);
    }

    private void checkState(String state, String gstin) {
        if (!tenants.isActiveState(state)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_STATE_UNKNOWN",
                    "This is not a state we support.").setProperty("field", "address.stateCode");
        }
        if (gstin != null && !gstin.startsWith(state)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_GSTIN_STATE_MISMATCH",
                    "The billing address state doesn't match the GSTIN state.").setProperty("field", "address.stateCode");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
