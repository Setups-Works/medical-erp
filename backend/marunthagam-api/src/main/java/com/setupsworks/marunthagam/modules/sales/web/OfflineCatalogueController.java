package com.setupsworks.marunthagam.modules.sales.web;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.sales.service.OfflineCatalogueService;
import com.setupsworks.marunthagam.modules.sales.service.OfflineCatalogueService.Catalogue;
import com.setupsworks.marunthagam.modules.sales.service.OfflineCatalogueService.Changes;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Tag(name = "Offline bills")
@RestController
@RequestMapping(path = "/api/v1/pos/offline-catalogue", produces = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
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
    Catalogue offlineCatalogue(@RequestParam(required = false) UUID deviceId, @RequestParam(required = false) UUID branchId) {
        return service.catalogue(deviceId, branchId);
    }

    @Schema(name = "OfflineHeldPart")
    record HeldPart(@Min(0) @Max(4095) int no, @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{0,64}") String hash) {
    }

    /** {@code parts}: what the computer already holds; empty for the whole copy. With both hashes (empty text for none yet) the answer has {@code extras}. */
    @Schema(name = "OfflineCatalogueChangesRequest")
    record ChangesRequest(UUID deviceId, UUID branchId, @NotNull @Size(max = 4096) List<@Valid @NotNull HeldPart> parts,
            @Pattern(regexp = "[A-Za-z0-9_-]{0,64}") String customersHash, @Pattern(regexp = "[A-Za-z0-9_-]{0,64}") String returnsHash) {
    }

    @Operation(summary = "What changed in the counter's offline copy",
            description = "The computer sends the hash of each part it holds and gets the copy's settings and only the parts that differ; a part with no medicines is to be removed. Send customersHash and returnsHash to also get extras: the computer's own number series, the customers it may bill (party.customer.view) and the bills it may take goods back from (returns.sales.manage).")
    @ApiResponse(responseCode = "200", description = "The settings and the changed parts")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND or SALES_POS_BRANCH_NOT_FOUND")
    @PostMapping("/changes")
    Changes offlineCatalogueChanges(@Valid @RequestBody ChangesRequest request) {
        return service.changes(request.deviceId(), request.branchId(),
                request.parts().stream().collect(Collectors.toMap(HeldPart::no, HeldPart::hash, (a, b) -> b)),
                request.customersHash(), request.returnsHash());
    }
}
