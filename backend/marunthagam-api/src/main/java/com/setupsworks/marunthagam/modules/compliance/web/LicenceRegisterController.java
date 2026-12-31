package com.setupsworks.marunthagam.modules.compliance.web;

import com.setupsworks.marunthagam.modules.compliance.dto.response.OwnLicenceRegisterResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PartyLicenceRegisterResponse;
import com.setupsworks.marunthagam.modules.compliance.service.LicenceRegisterService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Drug licence management (CMP-05, PTY-04). Permission checked here; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/licence-register", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.licence.view")
@Tag(name = "Licence register", description = "The business's own licences and its parties' licences with their expiry status.")
class LicenceRegisterController {

    private final LicenceRegisterService service;

    LicenceRegisterController(LicenceRegisterService service) {
        this.service = service;
    }

    @Operation(operationId = "getOwnLicenceRegister", summary = "The business's own licences (company and the viewer's branches) with expiry status and counts",
            description = "Needs compliance.licence.view. status = EXPIRED, EXPIRING or VALID (400 LICENCE_STATUS_INVALID); the counts cover every own licence shown to the viewer.")
    @GetMapping("/own")
    OwnLicenceRegisterResponse own(@RequestParam(required = false) String status) {
        return service.own(status);
    }

    @Operation(operationId = "getPartyLicenceRegister", summary = "Suppliers', retailers' and customers' licences, soonest expiry first",
            description = "Needs compliance.licence.view. status = EXPIRED, EXPIRING or VALID; q searches the party name or licence number.")
    @GetMapping("/parties")
    PartyLicenceRegisterResponse parties(@RequestParam(required = false) String status, @RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.parties(status, q, page, size);
    }
}
