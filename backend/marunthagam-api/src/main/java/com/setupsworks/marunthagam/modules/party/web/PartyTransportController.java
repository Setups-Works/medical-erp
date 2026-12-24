package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.PartyTransportService;
import com.setupsworks.marunthagam.modules.party.service.PartyTransportService.TransportDefaults;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A party's default transporter, transport mode and vehicle type (PTY-26). Permissions in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party transport defaults", description = "Default transporter, transport mode and vehicle type of one supplier or customer.")
class PartyTransportController {

    /** Whole set of values: an empty or missing one clears that default. */
    @Schema(name = "PartyTransportDefaultsRequest")
    record PartyTransportDefaultsRequest(UUID transporterId,
            @Size(max = 50) @Pattern(regexp = "[A-Z0-9_]*", message = "Choose a transport mode from the list.") String transportMode,
            @Size(max = 50) @Pattern(regexp = "[A-Z0-9_]*", message = "Choose a vehicle type from the list.") String vehicleType) {
    }

    private final PartyTransportService service;

    PartyTransportController(PartyTransportService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyTransportDefaults", summary = "Default transporter, transport mode and vehicle type",
            description = "ETag = the party's version. Includes the transport mode and vehicle type options.")
    @ApiResponse(responseCode = "200", description = "The defaults")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also a doctor or another tenant's party)")
    @GetMapping("/transport-defaults")
    ResponseEntity<TransportDefaults> getPartyTransportDefaults(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(operationId = "setPartyTransportDefaults", summary = "Set the default transport", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_MERGED")
    @ApiResponse(responseCode = "422", description = "PARTY_TRANSPORTER_INVALID, PARTY_TRANSPORT_MODE_INVALID, PARTY_VEHICLE_TYPE_INVALID, PARTY_TRANSPORT_DEFAULTS_OFF")
    @PutMapping(path = "/transport-defaults", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TransportDefaults> setPartyTransportDefaults(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyTransportDefaultsRequest r) {
        return tagged(service.set(id, r.transporterId(), r.transportMode(), r.vehicleType(),
                Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<TransportDefaults> tagged(TransportDefaults t) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }
}
