package com.setupsworks.marunthagam.modules.taxation.web;

import com.setupsworks.marunthagam.modules.taxation.dto.response.GstRegistrationListResponse;
import com.setupsworks.marunthagam.modules.taxation.service.GstRegistrationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** GST configuration page (/gst/settings, GST-09): the tenant's registrations, read-only. Permission checked here. */
@RequiresPermission("taxation.settings.manage")
@RestController
@RequestMapping(path = "/api/v1/gst", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "GST registrations", description = "The business's GST registrations (its companies), read-only. "
        + "They are changed in company set-up, not here.")
class GstRegistrationController {

    private final GstRegistrationService service;

    GstRegistrationController(GstRegistrationService service) {
        this.service = service;
    }

    @Operation(summary = "GST registrations of the business", description = "The primary company first. Each has its "
            + "GSTIN (empty when not registered), registration type, state and PAN.")
    @ApiResponse(responseCode = "200", description = "The tenant's companies")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/registrations")
    GstRegistrationListResponse registrations() {
        return service.list();
    }
}
