package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistSaleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistSettleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistClaimResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistHoldingResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSalePageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSaleResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSettlementPreviewResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSettlementResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSupplyPageResponse;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.Made;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Sub-stockist accounting (WHS-18). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/sub-stockists", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.substockist.view")
@Tag(name = "Sub-stockists", description = "Sub-stockist arrangements, the stock they hold, their secondary sales, claims and settlements. "
        + "Reading needs sales.substockist.view, writing sales.substockist.manage.")
class SubStockistController {

    private final SubStockistService service;

    SubStockistController(SubStockistService service) {
        this.service = service;
    }

    @Operation(operationId = "listSubStockists", summary = "Sub-stockists by name")
    @GetMapping
    SubStockistPageResponse list(@RequestParam(required = false) Boolean active, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(active, q, page, size);
    }

    @Operation(operationId = "getSubStockist", summary = "One sub-stockist; ETag = the version")
    @GetMapping("/{id}")
    ResponseEntity<SubStockistResponse> get(@PathVariable UUID id) {
        return tagged(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createSubStockist", summary = "Make a retailer a sub-stockist")
    @RequiresPermission("sales.substockist.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SubStockistResponse> create(@Valid @RequestBody SubStockistCreateRequest r) {
        return tagged(HttpStatus.CREATED, service.create(r));
    }

    @Operation(operationId = "updateSubStockist", summary = "Change the arrangement (If-Match = its version)")
    @RequiresPermission("sales.substockist.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SubStockistResponse> update(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SubStockistUpdateRequest r) {
        return tagged(HttpStatus.OK, service.update(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "getSubStockistStock", summary = "What they hold, per medicine: sent less returned less sold onwards")
    @GetMapping("/{id}/stock")
    List<SubStockistHoldingResponse> stock(@PathVariable UUID id) {
        return service.stock(id);
    }

    @Operation(operationId = "listSubStockistSupplies", summary = "Posted wholesale bills sent to them since the start date")
    @GetMapping("/{id}/supplies")
    SubStockistSupplyPageResponse supplies(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.supplies(id, page, size);
    }

    @Operation(operationId = "listSubStockistClaims", summary = "Their customer claims since the start date (the newest 500)")
    @GetMapping("/{id}/claims")
    List<SubStockistClaimResponse> claims(@PathVariable UUID id) {
        return service.claims(id);
    }

    @Operation(operationId = "listSubStockistSales", summary = "Their secondary sales, newest first")
    @GetMapping("/{id}/sales")
    SubStockistSalePageResponse sales(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.sales(id, page, size);
    }

    @Operation(operationId = "createSubStockistSale", summary = "Record a secondary sale they reported",
            description = "Send an Idempotency-Key (UUID); repeating it returns the first result (200). No stock or money of ours moves.")
    @RequiresPermission("sales.substockist.manage")
    @PostMapping(path = "/{id}/sales", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SubStockistSaleResponse> recordSale(@PathVariable UUID id, @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
            @Valid @RequestBody SubStockistSaleRequest r) {
        Made<SubStockistSaleResponse> made = service.recordSale(id, key, r);
        return ResponseEntity.status(made.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(made.value());
    }

    @Operation(operationId = "cancelSubStockistSale", summary = "Cancel a secondary sale (If-Match, reason)")
    @RequiresPermission("sales.substockist.manage")
    @PostMapping(path = "/{id}/sales/{saleId}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    SubStockistSaleResponse cancelSale(@PathVariable UUID id, @PathVariable UUID saleId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody SubStockistCancelRequest r) {
        return service.cancelSale(id, saleId, r, Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "previewSubStockistSettlement", summary = "What settling a period would record")
    @GetMapping("/{id}/settlements/preview")
    SubStockistSettlementPreviewResponse preview(@PathVariable UUID id, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.preview(id, from, to);
    }

    @Operation(operationId = "listSubStockistSettlements", summary = "Settlements, newest period first")
    @GetMapping("/{id}/settlements")
    List<SubStockistSettlementResponse> settlements(@PathVariable UUID id) {
        return service.settlements(id);
    }

    @Operation(operationId = "createSubStockistSettlement", summary = "Settle a period",
            description = "Send an Idempotency-Key (UUID). Records the commission on the period's secondary sales and the credit note that paid it; posts nothing.")
    @RequiresPermission("sales.substockist.manage")
    @PostMapping(path = "/{id}/settlements", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SubStockistSettlementResponse> settle(@PathVariable UUID id, @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
            @Valid @RequestBody SubStockistSettleRequest r) {
        Made<SubStockistSettlementResponse> made = service.settle(id, key, r);
        return ResponseEntity.status(made.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(made.value());
    }

    @Operation(operationId = "cancelSubStockistSettlement", summary = "Cancel a settlement (If-Match, reason)")
    @RequiresPermission("sales.substockist.manage")
    @PostMapping(path = "/{id}/settlements/{settlementId}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    SubStockistSettlementResponse cancelSettlement(@PathVariable UUID id, @PathVariable UUID settlementId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody SubStockistCancelRequest r) {
        return service.cancelSettlement(id, settlementId, r, Versions.fromIfMatch(ifMatch));
    }

    private static ResponseEntity<SubStockistResponse> tagged(HttpStatus status, SubStockistResponse v) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

}
