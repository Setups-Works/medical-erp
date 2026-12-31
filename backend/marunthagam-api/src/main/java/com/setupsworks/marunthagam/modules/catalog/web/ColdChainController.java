package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ColdChainPageResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ColdChainService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Cold-chain medicines storage report (INV-14). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/cold-chain-items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Cold-chain medicines", description = "Medicines that must be stored cold, with their temperature range.")
class ColdChainController {

    private final ColdChainService service;

    ColdChainController(ColdChainService service) {
        this.service = service;
    }

    @Operation(summary = "Medicines whose storage condition is cold chain (page envelope)",
            description = "By storage condition then name. q searches name and code; storageConditionId narrows to one "
                    + "condition; inactive medicines are left out unless includeInactive = true.")
    @ApiResponse(responseCode = "200", description = "The page of medicines")
    @ApiResponse(responseCode = "400", description = "Bad page or size")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ColdChainPageResponse listColdChainItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID storageConditionId,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, storageConditionId, includeInactive, page, size);
    }
}
