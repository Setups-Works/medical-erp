package com.setupsworks.marunthagam.modules.party.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.repository.PartyMasterStore;

import org.springframework.stereotype.Component;

/**
 * The part of a supplier's or customer's profile that the Add pages fill (kind, GST registration, rate mode, credit
 * limit, contacts, addresses, licences), shared by Supplier details and Customer details. Option values are codes;
 * labels come from {@code /api/v1/party-options}. Rows made before these fields existed have nulls and empty lists.
 */
@Component
public class PartyProfile {

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyContactView")
    public record Contact(UUID id, String type, String person, String designation, String email, String mobile,
            String officeNo) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyAddressView")
    public record Address(UUID id, String type, String name, String line1, String line2, String pincode, String stateCode,
            String district, String city) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyLicenceView")
    public record Licence(UUID id, String kind, String form, String number, LocalDate validFrom, LocalDate validTo,
            boolean hasScan) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyProfileView")
    public record Parts(String kind, String registrationType, String rateMode, String creditLimit, List<Contact> contacts,
            List<Address> addresses, List<Licence> licences, String gstStatus, String gstLegalName,
            java.time.Instant gstCheckedAt) {
    }

    private final PartyMasterStore store;

    PartyProfile(PartyMasterStore store) {
        this.store = store;
    }

    Parts load(UUID tenantId, UUID partyId) {
        PartyMasterStore.Master m = store.master(tenantId, partyId);
        return new Parts(m.kind(), m.registrationType(), m.rateMode(),
                m.creditLimit() == null ? null : m.creditLimit().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                store.contacts(tenantId, partyId).stream().map(c -> new Contact(c.id(), c.type(), c.person(),
                        c.designation(), c.email(), c.mobile(), c.officeNo())).toList(),
                store.addresses(tenantId, partyId).stream().map(a -> new Address(a.id(), a.type(), a.name(), a.line1(),
                        a.line2(), a.pincode(), a.stateCode(), a.district(), a.city())).toList(),
                store.licences(tenantId, partyId).stream().map(l -> new Licence(l.id(), l.kind(), l.form(), l.number(),
                        l.validFrom(), l.validTo(), l.hasScan())).toList(),
                m.gstStatus(), m.gstLegalName(), m.gstCheckedAt());
    }
}
