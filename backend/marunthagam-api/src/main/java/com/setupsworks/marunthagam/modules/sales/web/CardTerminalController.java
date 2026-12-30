package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.service.CardTerminalService;
import com.setupsworks.marunthagam.modules.sales.service.CardTerminalService.CardTerminal;
import com.setupsworks.marunthagam.modules.sales.service.CardTerminalService.CardTerminalInput;
import com.setupsworks.marunthagam.modules.sales.service.CardTerminalService.CardTerminalList;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Card machines (ADM-02). Permission is checked in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/card-terminals", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Card machines", description = "The card machines of each branch. No card data is ever kept.")
class CardTerminalController {

    private final CardTerminalService service;

    CardTerminalController(CardTerminalService service) {
        this.service = service;
    }

    record CardTerminalRequest(@NotNull(message = "Choose a branch.") UUID branchId,
            @NotBlank(message = "Enter a name for the machine.") @Size(max = 40) String name, @Size(max = 60) String provider,
            @Pattern(regexp = "\\s*|\\s*[A-Za-z0-9]{4,12}\\s*", message = "Enter the machine's ID (TID): 4 to 12 letters and digits. Never a card number.") String terminalCode,
            @NotNull Boolean active) {

        CardTerminalInput toInput() {
            return new CardTerminalInput(branchId, name, provider, terminalCode, active);
        }
    }

    @Operation(summary = "The card machines of your branches", description = "Needs sales.master.view. The ones in use first, then by name.")
    @ApiResponse(responseCode = "200", description = "The machines, and the branches a machine can be added to")
    @GetMapping
    CardTerminalList listCardTerminals() {
        return service.list();
    }

    @Operation(summary = "Add a card machine", description = "Needs sales.master.manage.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, SALES_CARD_TERMINAL_INVALID")
    @ApiResponse(responseCode = "409", description = "SALES_CARD_TERMINAL_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CardTerminal> createCardTerminal(@Valid @RequestBody CardTerminalRequest body) {
        CardTerminal t = service.create(body.toInput());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }

    @Operation(summary = "Change a card machine or switch it off", description = "If-Match: its version. The branch cannot change; branchId is ignored.")
    @ApiResponse(responseCode = "200", description = "Changed; ETag = the new version")
    @ApiResponse(responseCode = "404", description = "SALES_CARD_TERMINAL_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "SALES_CARD_TERMINAL_TAKEN, COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CardTerminal> updateCardTerminal(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CardTerminalRequest body) {
        CardTerminal t = service.update(id, body.toInput(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }
}
