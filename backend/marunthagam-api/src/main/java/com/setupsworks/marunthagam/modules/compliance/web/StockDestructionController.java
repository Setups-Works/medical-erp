package com.setupsworks.marunthagam.modules.compliance.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService;
import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService.Candidate;
import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService.Created;
import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService.Detail;
import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService.NewDestruction;
import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService.Options;
import com.setupsworks.marunthagam.modules.compliance.service.StockDestructionService.Page;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock destruction register (CMP-14). Permissions are checked in the service; the tenant comes from the token only. */
@Validated
@RestController
@RequestMapping(path = "/api/v1/stock-destructions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock destruction", description = "Records of expired or damaged stock destroyed, linked to the write-off that took it out of the books.")
class StockDestructionController {

    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";

    @Schema(name = "DestructionCancelRequest")
    record CancelRequest(String reason) {
    }

    private final StockDestructionService service;

    StockDestructionController(StockDestructionService service) {
        this.service = service;
    }

    @Operation(operationId = "getDestructionOptions", summary = "Reasons, methods and witness limits", description = "Needs compliance.destruction.view.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listDestructionCandidates", summary = "Approved write-offs of expired or damaged stock that still have quantity to record as destroyed", description = "Needs compliance.destruction.manage.")
    @GetMapping("/candidates")
    List<Candidate> candidates(@RequestParam(required = false) String q, @RequestParam(required = false) UUID branchId) {
        return service.candidates(q, branchId);
    }

    @Operation(operationId = "listStockDestructions", summary = "The destruction register, newest first", description = "Needs compliance.destruction.view. Only your own branches.")
    @GetMapping
    Page list(@RequestParam(required = false) String q, @RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(q, status, branchId, from, to, page, size);
    }

    @Operation(operationId = "getStockDestruction", summary = "One destruction record with its batches and witnesses", description = "Needs compliance.destruction.view. 404 DESTRUCTION_NOT_FOUND.")
    @GetMapping("/{id}")
    Detail get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "createStockDestruction", summary = "Record the destruction of expired or damaged stock",
            description = "Needs compliance.destruction.manage. Linked to an approved write-off; quantities cannot exceed what that write-off took out and is not yet recorded. Idempotency-Key (8-64 of letters, digits . _ : -) makes a retry return the original (200, replayed).")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Created> create(@RequestHeader(value = "Idempotency-Key", required = false) @Pattern(regexp = KEY) String key, @RequestBody NewDestruction body) {
        Created c = service.create(body, key);
        return ResponseEntity.status(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(c);
    }

    @Operation(operationId = "cancelStockDestruction", summary = "Cancel a mistaken destruction record", description = "Needs compliance.destruction.manage. If-Match = the record's version; the reason is kept and the quantities can be recorded again.")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail cancel(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody CancelRequest r) {
        return service.cancel(id, r.reason(), ifMatch);
    }
}
