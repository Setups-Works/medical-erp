package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemSubstitutesResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemSubstituteService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Substitutes of a medicine (CAT-09). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemSubstituteController {

    private final ItemSubstituteService service;

    ItemSubstituteController(ItemSubstituteService service) {
        this.service = service;
    }

    @Operation(summary = "Substitute medicines: the same salts and strengths in the same dosage form",
            description = "Other active medicines of the business whose composition (salts and strengths, in any "
                    + "order) and dosage form match. unavailableReason says why there is no lookup (NO_COMPOSITION, "
                    + "NO_DOSAGE_FORM). At most 100, by name. Read only.")
    @ApiResponse(responseCode = "200", description = "The substitutes (may be empty)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/substitutes")
    ItemSubstitutesResponse getItemSubstitutes(@PathVariable UUID id) {
        return service.substitutes(id);
    }
}
