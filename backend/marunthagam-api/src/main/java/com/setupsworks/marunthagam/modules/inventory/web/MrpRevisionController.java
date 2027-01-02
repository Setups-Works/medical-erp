package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.request.MrpRevisionRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ItemPriceHistoryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MrpRevisionResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MrpRevisionsResponse;
import com.setupsworks.marunthagam.modules.inventory.service.MrpRevisionService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** MRP revisions (INV-19). */
@Tag(name = "MRP revisions")
@RestController
@RequestMapping(path = "/api/v1/mrp-revisions", produces = MediaType.APPLICATION_JSON_VALUE)
class MrpRevisionController {

    private final MrpRevisionService service;

    MrpRevisionController(MrpRevisionService service) {
        this.service = service;
    }

    @Operation(operationId = "listMrpRevisions", summary = "MRP changes of a medicine, latest first (up to 100)", description = "Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "The changes with the batches each one reached")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ITEM_NOT_FOUND")
    @RequiresPermission("inventory.stock.view")
    @GetMapping
    MrpRevisionsResponse list(@RequestParam UUID itemId) {
        return service.list(itemId);
    }

    @Operation(operationId = "getItemPriceHistory", summary = "Every MRP the batches of a medicine have had, latest first (up to 100)", description = "Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "The price each batch came in at, and each change")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ITEM_NOT_FOUND")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/price-history")
    ItemPriceHistoryResponse history(@RequestParam UUID itemId) {
        return service.history(itemId);
    }

    @Operation(operationId = "createMrpRevision", summary = "Change the MRP of one batch, or of every batch of a medicine, from a date",
            description = "Needs inventory.mrp.revise. Applies in every branch, at once when the date is today, else by itself on that day. A PTR or PTS left out stays, held to the new MRP.")
    @ApiResponse(responseCode = "201", description = "Applied or scheduled")
    @ApiResponse(responseCode = "400", description = "INVENTORY_MRP_DATE_INVALID, _REASON_INVALID, _RATE_ABOVE, _PTR_NEEDED")
    @ApiResponse(responseCode = "409", description = "INVENTORY_MRP_NOTHING_TO_CHANGE, _BATCH_EXISTS, _ALREADY_SCHEDULED")
    @ApiResponse(responseCode = "422", description = "INVENTORY_MRP_INCREASE_OFF")
    @RequiresPermission("inventory.mrp.revise")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MrpRevisionResponse create(@Valid @RequestBody MrpRevisionRequest r) {
        return service.create(r);
    }

    @Operation(operationId = "cancelMrpRevision", summary = "Cancel an MRP change that is still waiting for its date", description = "Needs inventory.mrp.revise.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "404", description = "INVENTORY_MRP_REVISION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "INVENTORY_MRP_NOT_SCHEDULED")
    @RequiresPermission("inventory.mrp.revise")
    @PostMapping("/{id}/cancel")
    MrpRevisionResponse cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }
}
