package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockJournalRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockJournalReverseRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

@RestController
@Validated
@RequestMapping(path = "/api/v1/stock-journals", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock journals", description = "Convert or repack stock, for example bulk into loose packs.")
class StockJournalController {

    private final StockJournalService service;

    StockJournalController(StockJournalService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockJournalOptions", summary = "Branches and what the person may do")
    @RequiresPermission("inventory.journal.view")
    @GetMapping("/options")
    StockJournalOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listStockJournals", summary = "Stock journals, newest first")
    @RequiresPermission("inventory.journal.view")
    @GetMapping
    StockJournalPageResponse list(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, page, size);
    }

    @Operation(operationId = "getStockJournal", summary = "One journal with what it took and made")
    @RequiresPermission("inventory.journal.view")
    @GetMapping("/{id}")
    ResponseEntity<StockJournalDetailResponse> get(@PathVariable UUID id) {
        return reply(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createStockJournal", summary = "Post a stock journal", description = "Send an Idempotency-Key.")
    @RequiresPermission("inventory.journal.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockJournalDetailResponse> create(@RequestBody StockJournalRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        StockJournalService.Created c = service.create(request, idempotencyKey);
        return reply(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED, c.journal());
    }

    @Operation(operationId = "reverseStockJournal", summary = "Reverse a posted journal", description = "If-Match = version.")
    @RequiresPermission("inventory.journal.manage")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockJournalDetailResponse> reverse(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @RequestBody StockJournalReverseRequest request) {
        return reply(HttpStatus.OK, service.reverse(id, request.reason(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<StockJournalDetailResponse> reply(HttpStatus status, StockJournalDetailResponse d) {
        ResponseEntity.BodyBuilder b = ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(d.version()));
        if (status == HttpStatus.CREATED) {
            b.location(URI.create("/api/v1/stock-journals/" + d.id()));
        }
        return b.body(d);
    }
}
