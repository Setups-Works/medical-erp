package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier.Address;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the GST provider says about a GSTIN. */
@Schema(name = "GstinView")
public record GstinVerificationResponse(String gstin, String legalName, String tradeName, String status,
        String registrationType, LocalDate registeredOn, LocalDate cancelledOn, String constitution,
        List<String> natureOfBusiness, boolean eInvoiceEnabled, String stateCode, String pan, Address address,
        String source, Instant fetchedAt) {
}
