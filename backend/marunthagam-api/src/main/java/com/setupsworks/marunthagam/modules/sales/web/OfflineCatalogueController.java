package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineCatalogueChangesRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineCatalogueChangesResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineCatalogueResponse;
import com.setupsworks.marunthagam.modules.sales.service.OfflineCatalogueService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Offline bills")
@RestController
@RequestMapping(path = "/api/v1/pos/offline-catalogue", produces = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.bill.create")
class OfflineCatalogueController {

    private final OfflineCatalogueService service;

    OfflineCatalogueController(OfflineCatalogueService service) {
        this.service = service;
    }

    @Operation(summary = "The counter's read-only copy of a branch, for billing offline",
            description = "deviceId: the registered computer (its branch is used); else branchId, or the only branch the person works at. No customer, patient or cost data.")
    @ApiResponse(responseCode = "200", description = "Medicines with sellable stock, limits and settings")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND or SALES_POS_BRANCH_NOT_FOUND")
    @GetMapping
    OfflineCatalogueResponse offlineCatalogue(@RequestParam(required = false) UUID deviceId, @RequestParam(required = false) UUID branchId) {
        return service.catalogue(deviceId, branchId);
    }

    @Operation(summary = "What changed in the counter's offline copy",
            description = "The computer sends the hash of each part it holds and gets the copy's settings and only the parts that differ; a part with no medicines is to be removed. Send customersHash and returnsHash to also get extras: the computer's own number series, the customers it may bill (party.customer.view) and the bills it may take goods back from (returns.sales.manage).")
    @ApiResponse(responseCode = "200", description = "The settings and the changed parts")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND or SALES_POS_BRANCH_NOT_FOUND")
    @PostMapping("/changes")
    OfflineCatalogueChangesResponse offlineCatalogueChanges(@Valid @RequestBody OfflineCatalogueChangesRequest request) {
        return service.changes(request);
    }
}
