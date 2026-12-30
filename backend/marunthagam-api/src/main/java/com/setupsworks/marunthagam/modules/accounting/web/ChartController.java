package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.ChartService;
import com.setupsworks.marunthagam.modules.accounting.service.ChartService.Chart;
import com.setupsworks.marunthagam.modules.accounting.service.ChartService.ChartLedger;
import com.setupsworks.marunthagam.modules.accounting.service.ChartService.GroupView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Books")
class ChartController {

    record RenameRequest(@NotBlank(message = "Enter a name.") @Size(max = 120) String name) {
    }

    record NewGroupRequest(@NotNull(message = "Choose the group it sits under.") UUID parentId,
            @NotBlank(message = "Enter a name.") @Size(max = 120) String name) {
    }

    record MoveGroupRequest(@NotNull(message = "Choose the group it sits under.") UUID parentId) {
    }

    record OpeningRequest(@NotBlank(message = "Enter an amount.") @Size(max = 16) String amount, @Size(max = 2) String side) {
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

    @Operation(summary = "Add a sub-group of your own")
    @ApiResponse(responseCode = "201", description = "Saved; it has the nature of its parent")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN")
    @PostMapping(path = "/ledger-groups", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<GroupView> addGroup(@Valid @RequestBody NewGroupRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addGroup(r.parentId(), r.name()));
    }

    @Operation(summary = "Set or clear a ledger's opening balance")
    @ApiResponse(responseCode = "200", description = "Saved; an amount of 0 clears it")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_LEDGER_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_IS_PARTY")
    @PutMapping(path = "/ledgers/{id}/opening", consumes = MediaType.APPLICATION_JSON_VALUE)
    ChartLedger setOpening(@PathVariable UUID id, @Valid @RequestBody OpeningRequest r) {
        return service.setOpening(id, r.amount(), r.side());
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

    @Operation(summary = "Move a ledger group of your own under another group")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_GROUP_LOOP or ACCOUNTING_GROUP_NATURE_DIFFERS")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_GROUP_IS_SYSTEM")
    @PutMapping(path = "/ledger-groups/{id}/parent", consumes = MediaType.APPLICATION_JSON_VALUE)
    GroupView moveGroup(@PathVariable UUID id, @Valid @RequestBody MoveGroupRequest r) {
        return service.moveGroup(id, r.parentId());
    }

    @Operation(summary = "Delete an empty ledger group of your own")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_GROUP_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_GROUP_IS_SYSTEM or ACCOUNTING_GROUP_NOT_EMPTY")
    @DeleteMapping("/ledger-groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteGroup(@PathVariable UUID id) {
        service.deleteGroup(id);
    }
}
