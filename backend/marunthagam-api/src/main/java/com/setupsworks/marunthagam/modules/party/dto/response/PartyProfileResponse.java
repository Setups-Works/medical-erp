package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The part of a supplier's or customer's profile that the Add pages fill. Option values are codes; labels come from
 * {@code /api/v1/party-options}. Rows made before these fields existed have nulls and empty lists.
 */
@Schema(name = "PartyProfileView")
public record PartyProfileResponse(String kind, String registrationType, String rateMode, String creditLimit,
        List<Contact> contacts, List<Address> addresses, List<Licence> licences, String gstStatus,
        String gstLegalName, Instant gstCheckedAt) {

    @Schema(name = "PartyContactView")
    public record Contact(UUID id, String type, String person, String designation, String email, String mobile,
            String officeNo) {
    }

    @Schema(name = "PartyAddressView")
    public record Address(UUID id, String type, String name, String line1, String line2, String pincode,
            String stateCode, String district, String city) {
    }

    @Schema(name = "PartyLicenceView")
    public record Licence(UUID id, String kind, String form, String number, LocalDate validFrom, LocalDate validTo,
            boolean hasScan) {
    }
}
