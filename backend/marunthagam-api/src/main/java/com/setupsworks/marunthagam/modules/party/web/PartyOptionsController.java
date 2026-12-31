package com.setupsworks.marunthagam.modules.party.web;

import com.setupsworks.marunthagam.modules.party.dto.response.PartyOptionsResponse;
import com.setupsworks.marunthagam.modules.party.service.PartyOptionsService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Option lists for the Add supplier and Add customer forms. Tenant from the token; no tenant data in the lists. */
@RestController
@RequestMapping(path = "/api/v1/party-options", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party options", description = "Types, GST registration types, contact / address / licence kinds and states.")
class PartyOptionsController {

    private final PartyOptionsService service;

    PartyOptionsController(PartyOptionsService service) {
        this.service = service;
    }

    @Operation(summary = "Option lists of the supplier and customer forms",
            description = "Needs one of party.supplier.create / .view, party.customer.create / .view. A registration "
                    + "type carries gstinRule (REQUIRED, OPTIONAL or NOT_ALLOWED) and inputCredit (null = not confirmed).")
    @ApiResponse(responseCode = "200", description = "The lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission({ "party.supplier.create", "party.customer.create", "party.supplier.view", "party.customer.view" })
    PartyOptionsResponse options() {
        return service.options();
    }
}
