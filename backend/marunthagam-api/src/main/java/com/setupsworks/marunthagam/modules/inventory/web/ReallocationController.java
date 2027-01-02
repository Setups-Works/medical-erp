package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.response.ReallocationResultResponse;
import com.setupsworks.marunthagam.modules.inventory.service.ReallocationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock reallocation suggestions (INV-22). Read-only; the transfer itself is made with the stock transfer API. */
@RestController
@RequestMapping(path = "/api/v1/stock-reallocation", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock reallocation", description = "Suggestions to move non-moving or short-expiry stock to branches that sell it or to the warehouse.")
class ReallocationController {

    private final ReallocationService service;

    ReallocationController(ReallocationService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockReallocationSuggestions", summary = "Where non-moving or short-expiry stock could go",
            description = "Needs inventory.reallocation.view. Only branches the person works at are sources. fromBranchId and reason (SHORT_EXPIRY, NON_MOVING) narrow it. "
                    + "Each suggestion is one source branch, one medicine and one destination (the branch that sells it and is short of it, else the head office) with a quantity in whole packs. "
                    + "The thresholds used are in the answer. Create the transfer with POST /api/v1/stock-transfers (inventory.transfer.manage).")
    @ApiResponse(responseCode = "200", description = "Suggestions, soonest expiry first")
    @ApiResponse(responseCode = "400", description = "INVENTORY_REALLOCATION_REASON_INVALID, INVENTORY_REALLOCATION_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.reallocation.view")
    @GetMapping("/suggestions")
    ReallocationResultResponse suggestions(@RequestParam(required = false) UUID fromBranchId, @RequestParam(required = false) String reason) {
        return service.suggestions(fromBranchId, reason);
    }
}
