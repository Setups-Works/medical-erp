package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService.Created;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService.Detail;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService.NewJournal;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService.Options;
import com.setupsworks.marunthagam.modules.inventory.service.StockJournalService.Page;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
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

    @Schema(name = "StockJournalReverseRequest")
    record ReverseRequest(String reason) {
    }

    private final StockJournalService service;

    StockJournalController(StockJournalService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockJournalOptions", summary = "Branches and what the person may do")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listStockJournals", summary = "Stock journals, newest first")
    @GetMapping
    Page list(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, page, size);
    }

    @Operation(operationId = "getStockJournal", summary = "One journal with what it took and made")
    @GetMapping("/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        return reply(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createStockJournal", summary = "Post a stock journal", description = "Send an Idempotency-Key.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> create(@RequestBody NewJournal request,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created c = service.create(request, idempotencyKey);
        return reply(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED, c.journal());
    }

    @Operation(operationId = "reverseStockJournal", summary = "Reverse a posted journal", description = "If-Match = version.")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> reverse(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @RequestBody ReverseRequest request) {
        return reply(HttpStatus.OK, service.reverse(id, request.reason(), ifMatch));
    }

    private static ResponseEntity<Detail> reply(HttpStatus status, Detail d) {
        ResponseEntity.BodyBuilder b = ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(d.version()));
        if (status == HttpStatus.CREATED) {
            b.location(URI.create("/api/v1/stock-journals/" + d.id()));
        }
        return b.body(d);
    }
}
