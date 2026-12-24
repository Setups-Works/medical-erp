package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.repository.PartyMasterStore;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The option lists the Add supplier / Add customer forms are built from (rule 13: no list is written in the page):
 * types, GST registration types with their GSTIN rule, rate modes, contact / address / licence kinds, drug licence
 * forms and the states. Anyone who may add or see a supplier or a customer may read them.
 */
@Service
public class PartyOptionsService {

    /** {@code gstinRule}: REQUIRED, OPTIONAL or NOT_ALLOWED. {@code inputCredit}: null = not confirmed. */
    public record RegistrationOption(String code, String label, String gstinRule, Boolean inputCredit) {
    }

    public record StateOption(String code, String name) {
    }

    public record PartyOptions(List<LookupItem> supplierTypes, List<LookupItem> customerTypes,
            List<RegistrationOption> registrationTypes, List<LookupItem> rateModes, List<LookupItem> contactTypes,
            List<LookupItem> addressTypes, List<LookupItem> licenceKinds, List<LookupItem> drugLicenceForms,
            List<StateOption> states) {
    }

    private final LookupLists lookups;
    private final PartyMasterStore master;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;

    PartyOptionsService(LookupLists lookups, PartyMasterStore master, TenantFacade tenants,
            PermissionChecker permissions) {
        this.lookups = lookups;
        this.master = master;
        this.tenants = tenants;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public PartyOptions options() {
        if (!permissions.has(PartyAddService.SUPPLIER_CREATE) && !permissions.has(PartyAddService.CUSTOMER_CREATE)
                && !permissions.has(SupplierListService.VIEW) && !permissions.has(CustomerListService.VIEW)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED",
                    "You don't have permission to do this.");
        }
        return optionsUnchecked();
    }

    /** The same lists without a permission check: the public registration form (PTY-33) has no signed-in person. */
    @Transactional(readOnly = true)
    public PartyOptions optionsUnchecked() {
        return new PartyOptions(lookups.options("vendor_type"),
                lookups.options("customer_type").stream().filter(o -> !PartyAddService.DOCTOR_KIND.equals(o.code())).toList(),
                master.registrationTypes().stream()
                        .map(r -> new RegistrationOption(r.code(), r.label(), r.gstinRule(), r.inputCredit())).toList(),
                lookups.options("rate_tax_mode"), lookups.options("party_contact_type"),
                lookups.options("party_address_type"), lookups.options("party_licence_kind"),
                lookups.options("drug_licence_form"),
                tenants.activeStates().stream().map(s -> new StateOption(s.code(), s.name())).toList());
    }
}
