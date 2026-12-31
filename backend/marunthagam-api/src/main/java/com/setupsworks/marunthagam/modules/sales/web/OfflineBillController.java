package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineBillDismissRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineBillSendRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineBillListResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineBillResponse;
import com.setupsworks.marunthagam.modules.sales.service.OfflineBillService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Offline bills")
@RestController
@RequestMapping(path = "/api/v1/pos/offline-bills", produces = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sync.device.manage")
class OfflineBillController {

    private final OfflineBillService service;

    OfflineBillController(OfflineBillService service) {
        this.service = service;
    }

    @Operation(summary = "Send one bill made offline",
            description = "payload is the POS bill request as the exact JSON text the device signed, with an optional offline {priced,total,docNo} block: a bill priced offline gets no offers, a different server total quarantines it, and docNo is the number the computer printed from its own series. With kind RETURN it is a sales return taken offline: {kind,branchId,invoiceId or billKey,reasonCode,returnLines[{lineNo,qty,saleable}],offline{total,docNo}}, refunded in cash; it needs returns.sales.manage. Replays return the same result.")
    @ApiResponse(responseCode = "200", description = "POSTED, or QUARANTINED with the reason")
    @RequiresPermission({"sales.bill.create", "returns.sales.manage"})
    @PostMapping
    OfflineBillResponse sendOfflineBill(@Valid @RequestBody OfflineBillSendRequest body) {
        return service.receive(body);
    }

    @Operation(summary = "Offline bills by status")
    @ApiResponse(responseCode = "200", description = "Newest first, at most 200")
    @RequiresPermission("sync.device.view")
    @GetMapping
    OfflineBillListResponse listOfflineBills(@RequestParam(defaultValue = "QUARANTINED") @Pattern(regexp = "POSTED|QUARANTINED|DISMISSED") String status) {
        return service.list(status);
    }

    @Operation(summary = "Post a quarantined bill after review", description = "Never for a failed signature.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "422", description = "SYNC_OFFLINE_BILL_* or the rule the bill still breaks")
    @PostMapping("/{id}/retry")
    OfflineBillResponse retryOfflineBill(@PathVariable UUID id) {
        return service.retry(id);
    }

    @Operation(summary = "Set a quarantined bill aside for good, saying why")
    @ApiResponse(responseCode = "200", description = "Dismissed")
    @PostMapping("/{id}/dismiss")
    OfflineBillResponse dismissOfflineBill(@PathVariable UUID id, @Valid @RequestBody OfflineBillDismissRequest body) {
        return service.dismiss(id, body);
    }
}
