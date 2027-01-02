package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.RateContractRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.RateContractResponse;
import com.setupsworks.marunthagam.modules.purchase.service.RateContractService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Distributor rate contracts (PTY-14). Permissions are checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/rate-contracts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Rate contracts", description = "What a distributor agreed for a medicine between two dates.")
@RequiresPermission("purchase.ratecontract.view")
class RateContractController {

    private final RateContractService service;

    RateContractController(RateContractService service) {
        this.service = service;
    }

    @Operation(summary = "A supplier's rate contracts")
    @ApiResponse(responseCode = "200", description = "Up to 500, by medicine")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also another tenant's supplier)")
    @GetMapping
    List<RateContractResponse> listRateContracts(@RequestParam UUID supplierId) {
        return service.list(supplierId);
    }

    @Operation(summary = "Add a rate contract")
    @ApiResponse(responseCode = "201", description = "Saved; ETag = the version")
    @ApiResponse(responseCode = "409", description = "PURCHASE_CONTRACT_OVERLAP")
    @RequiresPermission("purchase.ratecontract.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RateContractResponse> createRateContract(@RequestParam UUID supplierId,
            @Valid @RequestBody RateContractRequest r) {
        RateContractResponse v = service.create(supplierId, r);
        return ResponseEntity.created(URI.create("/api/v1/rate-contracts/" + v.id()))
                .header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Change a rate contract", description = "If-Match: its version. The medicine can't change.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_CONTRACT_OVERLAP")
    @RequiresPermission("purchase.ratecontract.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RateContractResponse> changeRateContract(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody RateContractRequest r) {
        RateContractResponse v = service.change(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Remove a rate contract", description = "If-Match: its version.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @RequiresPermission("purchase.ratecontract.manage")
    @DeleteMapping("/{id}")
    ResponseEntity<Void> removeRateContract(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.remove(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.noContent().build();
    }
}
