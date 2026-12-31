package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.request.LedgerOpeningRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.MoveLedgerGroupRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.NewLedgerGroupRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.RenameLedgerRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ChartLedgerResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ChartResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerGroupResponse;
import com.setupsworks.marunthagam.modules.accounting.service.ChartService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The chart of accounts: ledger groups and ledgers (ACX-01). */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Books")
@RequiresPermission("accounting.books.view")
class ChartController {

    private final ChartService service;

    ChartController(ChartService service) {
        this.service = service;
    }

    @Operation(summary = "The ledger groups and ledgers", description = "Creates the default chart first if it is missing.")
    @ApiResponse(responseCode = "200", description = "Groups in order, and the ledgers under them")
    @GetMapping("/chart")
    ChartResponse chart() {
        return service.chart();
    }

    @Operation(summary = "Add a sub-group of your own")
    @ApiResponse(responseCode = "201", description = "Saved; it has the nature of its parent")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN")
    @RequiresPermission("accounting.ledger.manage")
    @PostMapping(path = "/ledger-groups", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LedgerGroupResponse> addGroup(@Valid @RequestBody NewLedgerGroupRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addGroup(r));
    }

    @Operation(summary = "Set or clear a ledger's opening balance")
    @ApiResponse(responseCode = "200", description = "Saved; an amount of 0 clears it")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_LEDGER_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_IS_PARTY")
    @RequiresPermission("accounting.opening.manage")
    @PutMapping(path = "/ledgers/{id}/opening", consumes = MediaType.APPLICATION_JSON_VALUE)
    ChartLedgerResponse setOpening(@PathVariable UUID id, @Valid @RequestBody LedgerOpeningRequest r) {
        return service.setOpening(id, r);
    }

    @Operation(summary = "Rename a ledger")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_LEDGER_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN, ACCOUNTING_LEDGER_IS_PARTY")
    @RequiresPermission("accounting.ledger.manage")
    @PutMapping(path = "/ledgers/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ChartLedgerResponse renameLedger(@PathVariable UUID id, @Valid @RequestBody RenameLedgerRequest r) {
        return service.renameLedger(id, r.name());
    }

    @Operation(summary = "Rename a ledger group")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN")
    @RequiresPermission("accounting.ledger.manage")
    @PutMapping(path = "/ledger-groups/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    LedgerGroupResponse renameGroup(@PathVariable UUID id, @Valid @RequestBody RenameLedgerRequest r) {
        return service.renameGroup(id, r.name());
    }

    @Operation(summary = "Move a ledger group of your own under another group")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_GROUP_LOOP or ACCOUNTING_GROUP_NATURE_DIFFERS")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_GROUP_IS_SYSTEM")
    @RequiresPermission("accounting.ledger.manage")
    @PutMapping(path = "/ledger-groups/{id}/parent", consumes = MediaType.APPLICATION_JSON_VALUE)
    LedgerGroupResponse moveGroup(@PathVariable UUID id, @Valid @RequestBody MoveLedgerGroupRequest r) {
        return service.moveGroup(id, r.parentId());
    }

    @Operation(summary = "Delete an empty ledger group of your own")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_GROUP_IS_SYSTEM or ACCOUNTING_GROUP_NOT_EMPTY")
    @RequiresPermission("accounting.ledger.manage")
    @DeleteMapping("/ledger-groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteGroup(@PathVariable UUID id) {
        service.deleteGroup(id);
    }
}
