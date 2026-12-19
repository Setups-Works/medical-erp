package com.setupsworks.meno.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.meno.modules.accounting.service.ChartService;
import com.setupsworks.meno.modules.accounting.service.ChartService.Chart;
import com.setupsworks.meno.modules.accounting.service.ChartService.ChartLedger;
import com.setupsworks.meno.modules.accounting.service.ChartService.GroupView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Books")
class ChartController {

    record RenameRequest(@NotBlank(message = "Enter a name.") @Size(max = 120) String name) {
    }

    private final ChartService service;

    ChartController(ChartService service) {
        this.service = service;
    }

    @Operation(summary = "The ledger groups and ledgers", description = "Creates the default chart first if it is missing.")
    @ApiResponse(responseCode = "200", description = "Groups in order, and the ledgers under them")
    @GetMapping("/chart")
    Chart chart() {
        return service.chart();
    }

    @Operation(summary = "Rename a ledger")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_LEDGER_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN, ACCOUNTING_LEDGER_IS_PARTY")
    @PutMapping(path = "/ledgers/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ChartLedger renameLedger(@PathVariable UUID id, @Valid @RequestBody RenameRequest r) {
        return service.renameLedger(id, r.name());
    }

    @Operation(summary = "Rename a ledger group")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN")
    @PutMapping(path = "/ledger-groups/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    GroupView renameGroup(@PathVariable UUID id, @Valid @RequestBody RenameRequest r) {
        return service.renameGroup(id, r.name());
    }
}
