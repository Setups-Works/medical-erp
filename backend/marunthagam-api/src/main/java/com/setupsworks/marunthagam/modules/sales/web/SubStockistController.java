package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.ClaimView;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.HoldingView;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.LineInput;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.Made;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.Preview;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.ProfilePage;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.SaleInput;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.SalePage;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.SaleView;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.SettleInput;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.SettlementView;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.SupplyPage;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.Terms;
import com.setupsworks.marunthagam.modules.sales.service.SubStockistService.View;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
@Tag(name = "Sub-stockists", description = "Sub-stockist arrangements, the stock they hold, their secondary sales, claims and settlements. "
        + "Reading needs sales.substockist.view, writing sales.substockist.manage.")
class SubStockistController {

    private final SubStockistService service;

    SubStockistController(SubStockistService service) {
        this.service = service;
    }

    @Operation(operationId = "listSubStockists", summary = "Sub-stockists by name")
    @GetMapping
    ProfilePage list(@RequestParam(required = false) Boolean active, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(active, q, page, size);
    }

    @Operation(operationId = "getSubStockist", summary = "One sub-stockist; ETag = the version")
    @GetMapping("/{id}")
    ResponseEntity<View> get(@PathVariable UUID id) {
        return tagged(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createSubStockist", summary = "Make a retailer a sub-stockist")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<View> create(@Valid @RequestBody SubStockistCreateRequest r) {
        return tagged(HttpStatus.CREATED, service.create(r.customerId(),
                new Terms(r.startDate(), r.commissionPercent(), r.territory(), r.notes(), true)));
    }

    @Operation(operationId = "updateSubStockist", summary = "Change the arrangement (If-Match = its version)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<View> update(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SubStockistUpdateRequest r) {
        return tagged(HttpStatus.OK, service.update(id, ifMatch,
                new Terms(r.startDate(), r.commissionPercent(), r.territory(), r.notes(), r.active())));
    }

    @Operation(operationId = "getSubStockistStock", summary = "What they hold, per medicine: sent less returned less sold onwards")
    @GetMapping("/{id}/stock")
    List<HoldingView> stock(@PathVariable UUID id) {
        return service.stock(id);
    }

    @Operation(operationId = "listSubStockistSupplies", summary = "Posted wholesale bills sent to them since the start date")
    @GetMapping("/{id}/supplies")
    SupplyPage supplies(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.supplies(id, page, size);
    }

    @Operation(operationId = "listSubStockistClaims", summary = "Their customer claims since the start date (the newest 500)")
    @GetMapping("/{id}/claims")
    List<ClaimView> claims(@PathVariable UUID id) {
        return service.claims(id);
    }

    @Operation(operationId = "listSubStockistSales", summary = "Their secondary sales, newest first")
    @GetMapping("/{id}/sales")
    SalePage sales(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.sales(id, page, size);
    }

    @Operation(operationId = "createSubStockistSale", summary = "Record a secondary sale they reported",
            description = "Send an Idempotency-Key (UUID); repeating it returns the first result (200). No stock or money of ours moves.")
    @PostMapping(path = "/{id}/sales", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SaleView> recordSale(@PathVariable UUID id, @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
            @Valid @RequestBody SubStockistSaleRequest r) {
        Made<SaleView> made = service.recordSale(id, key, new SaleInput(r.docDate(), r.soldTo(), r.reference(), r.notes(),
                r.lines().stream().map(l -> new LineInput(l.itemId(), l.batchNo(), l.qty(), l.freeQty(), l.rate())).toList()));
        return ResponseEntity.status(made.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(made.value());
    }

    @Operation(operationId = "cancelSubStockistSale", summary = "Cancel a secondary sale (If-Match, reason)")
    @PostMapping(path = "/{id}/sales/{saleId}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    SaleView cancelSale(@PathVariable UUID id, @PathVariable UUID saleId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody SubStockistCancelRequest r) {
        return service.cancelSale(id, saleId, ifMatch, r.reason());
    }

    @Operation(operationId = "previewSubStockistSettlement", summary = "What settling a period would record")
    @GetMapping("/{id}/settlements/preview")
    Preview preview(@PathVariable UUID id, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.preview(id, from, to);
    }

    @Operation(operationId = "listSubStockistSettlements", summary = "Settlements, newest period first")
    @GetMapping("/{id}/settlements")
    List<SettlementView> settlements(@PathVariable UUID id) {
        return service.settlements(id);
    }

    @Operation(operationId = "createSubStockistSettlement", summary = "Settle a period",
            description = "Send an Idempotency-Key (UUID). Records the commission on the period's secondary sales and the credit note that paid it; posts nothing.")
    @PostMapping(path = "/{id}/settlements", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SettlementView> settle(@PathVariable UUID id, @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
            @Valid @RequestBody SubStockistSettleRequest r) {
        Made<SettlementView> made = service.settle(id, key,
                new SettleInput(r.from(), r.to(), r.creditNoteNo(), r.creditNoteDate(), r.notes()));
        return ResponseEntity.status(made.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(made.value());
    }

    @Operation(operationId = "cancelSubStockistSettlement", summary = "Cancel a settlement (If-Match, reason)")
    @PostMapping(path = "/{id}/settlements/{settlementId}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    SettlementView cancelSettlement(@PathVariable UUID id, @PathVariable UUID settlementId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody SubStockistCancelRequest r) {
        return service.cancelSettlement(id, settlementId, ifMatch, r.reason());
    }

    private static ResponseEntity<View> tagged(HttpStatus status, View v) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    record SubStockistCreateRequest(@NotNull UUID customerId, @NotNull LocalDate startDate,
            @Pattern(regexp = "^$|" + SubStockistRules.PERCENT_PATTERN, message = SubStockistRules.PERCENT_MESSAGE) String commissionPercent,
            @Size(max = SubStockistRules.TERRITORY_MAX) String territory, @Size(max = SubStockistRules.NOTES_MAX) String notes) {
    }

    record SubStockistUpdateRequest(@NotNull LocalDate startDate,
            @Pattern(regexp = "^$|" + SubStockistRules.PERCENT_PATTERN, message = SubStockistRules.PERCENT_MESSAGE) String commissionPercent,
            @Size(max = SubStockistRules.TERRITORY_MAX) String territory, @Size(max = SubStockistRules.NOTES_MAX) String notes,
            @NotNull Boolean active) {
    }

    record SubStockistSaleLineRequest(@NotNull UUID itemId, @Size(max = SubStockistRules.BATCH_MAX) String batchNo,
            @NotNull @Pattern(regexp = SubStockistRules.QTY_PATTERN, message = SubStockistRules.QTY_MESSAGE) String qty,
            @Pattern(regexp = "^$|" + SubStockistRules.QTY_PATTERN, message = SubStockistRules.QTY_MESSAGE) String freeQty,
            @NotNull @Pattern(regexp = SubStockistRules.RATE_PATTERN, message = SubStockistRules.RATE_MESSAGE) String rate) {
    }

    record SubStockistSaleRequest(@NotNull LocalDate docDate, @NotBlank @Size(max = SubStockistRules.SOLD_TO_MAX) String soldTo,
            @Size(max = SubStockistRules.REFERENCE_MAX) String reference, @Size(max = SubStockistRules.NOTES_MAX) String notes,
            @NotEmpty @Size(max = SubStockistRules.MAX_LINES) List<@Valid @NotNull SubStockistSaleLineRequest> lines) {
    }

    record SubStockistSettleRequest(@NotNull LocalDate from, @NotNull LocalDate to,
            @Size(max = SubStockistRules.REFERENCE_MAX) String creditNoteNo, LocalDate creditNoteDate,
            @Size(max = SubStockistRules.NOTES_MAX) String notes) {
    }

    record SubStockistCancelRequest(@NotBlank @Size(max = SubStockistRules.REASON_MAX) String reason) {
    }
}
