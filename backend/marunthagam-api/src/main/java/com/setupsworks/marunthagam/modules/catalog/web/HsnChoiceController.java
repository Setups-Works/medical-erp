package com.setupsworks.marunthagam.modules.catalog.web;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.dto.response.HsnChoicesResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.HsnTaxResponse;
import com.setupsworks.marunthagam.modules.catalog.service.HsnChoiceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Pattern;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HSN codes and their GST for the medicine form (CAT-14). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.manage")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class HsnChoiceController {

    private final HsnChoiceService service;

    HsnChoiceController(HsnChoiceService service) {
        this.service = service;
    }

    @Operation(summary = "HSN codes to pick from on the medicine form",
            description = "Common pharmacy HSN codes and the business's own mapped codes, each with its GST today when "
                    + "it has one. Any other 4, 6 or 8 digit code can still be saved.")
    @ApiResponse(responseCode = "200", description = "The codes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/hsn-codes")
    HsnChoicesResponse hsnCodes() {
        return service.choices();
    }

    @Operation(summary = "The GST an HSN code carries today",
            description = "From the business's HSN mapping (GST configuration). mapped = false when the HSN has no "
                    + "mapping today: a non-pharma medicine may then carry its own rate.")
    @ApiResponse(responseCode = "200", description = "The rate, or mapped = false")
    @ApiResponse(responseCode = "400", description = "Field errors (the HSN has 4, 6 or 8 digits)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/hsn-tax")
    HsnTaxResponse hsnTax(@RequestParam @Pattern(regexp = "[0-9]{4}([0-9]{2}){0,2}",
            message = ItemFieldRules.HSN_MESSAGE) String hsn) {
        return service.tax(hsn);
    }
}
