package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.domain.EwayRules;
import com.setupsworks.marunthagam.modules.sales.service.EwayBillService;
import com.setupsworks.marunthagam.modules.sales.service.EwayBillService.Detail;
import com.setupsworks.marunthagam.modules.sales.service.EwayBillService.Options;
import com.setupsworks.marunthagam.modules.sales.service.EwayBillService.Page;
import com.setupsworks.marunthagam.modules.sales.service.EwayBillService.PartB;
import com.setupsworks.marunthagam.modules.sales.service.EwayBillService.Readiness;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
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

/** E-way bill workflow (/gst/eway-bills, WHS-07). Thin: validates, calls the service. Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/eway-bills", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "E-way bills", description = "Prepare the data of an e-way bill for a posted invoice above the limit, export the portal's bulk-upload file and "
        + "record the number the portal gave. Marunthagam never generates or cancels a bill on the portal. Every change sends If-Match (the version).")
class EwayBillController {

    private final EwayBillService service;

    EwayBillController(EwayBillService service) {
        this.service = service;
    }

    @Operation(summary = "Modes, vehicle types, the limit and the field limits", description = "Needs sales.eway.view.")
    @ApiResponse(responseCode = "200", description = "The options")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(summary = "Invoices that need a bill, and the bills made for them",
            description = "status TO_PREPARE (posted, above the limit, no live bill), PREPARED, GENERATED, CANCELLED or ALL (default: the first three). Filters q (invoice number or customer, 2+ letters) "
                    + "and from / to (invoice date). summary counts every status. Needs sales.eway.view.")
    @ApiResponse(responseCode = "200", description = "A page of rows")
    @ApiResponse(responseCode = "400", description = "EWAY_STATUS_INVALID, EWAY_SEARCH_TOO_SHORT, EWAY_DATE_RANGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    Page list(@RequestParam(required = false) @Size(max = 20) String status, @RequestParam(required = false) @Size(max = 60) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, q, from, to, page, size);
    }

    @Operation(summary = "Can this invoice get a bill?", description = "Whether it is posted and above the limit, what data is missing (in words), and the invoice's dispatch details to prefill the transport form. Needs sales.eway.view.")
    @ApiResponse(responseCode = "200", description = "Readiness")
    @ApiResponse(responseCode = "404", description = "EWAY_INVOICE_NOT_FOUND (also another business's)")
    @GetMapping("/readiness")
    Readiness readiness(@RequestParam UUID invoiceId) {
        return service.readiness(invoiceId);
    }

    @Operation(summary = "One bill", description = "ETag = the version. Needs sales.eway.view.")
    @ApiResponse(responseCode = "200", description = "The bill")
    @ApiResponse(responseCode = "404", description = "EWAY_BILL_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(summary = "Prepare the e-way bill data of an invoice", description = "Needs sales.eway.manage. One live bill per invoice; a cancelled one frees it.")
    @ApiResponse(responseCode = "201", description = "Prepared")
    @ApiResponse(responseCode = "400", description = "EWAY_MODE_INVALID, EWAY_VEHICLE_TYPE_INVALID, EWAY_VEHICLE_INVALID, EWAY_TRANSPORTER_GSTIN_INVALID, EWAY_TRANSPORTER_NAME_INVALID, EWAY_TRANS_DOC_INVALID, "
            + "EWAY_TRANS_DOC_DATE_INVALID, EWAY_PART_B_REQUIRED, EWAY_DISTANCE_INVALID, field errors")
    @ApiResponse(responseCode = "404", description = "EWAY_INVOICE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "EWAY_INVOICE_NOT_POSTED, EWAY_ALREADY_PREPARED")
    @ApiResponse(responseCode = "422", description = "EWAY_BELOW_THRESHOLD, EWAY_DATA_MISSING")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> prepare(@Valid @RequestBody PrepareRequest r) {
        Detail d = service.prepare(r.invoiceId(), r.partB().toPartB());
        return ResponseEntity.status(201).location(java.net.URI.create("/api/v1/eway-bills/" + d.id())).header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Change the transport details (Part B) of a prepared bill", description = "If-Match = the version. Needs sales.eway.manage.")
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, EWAY_NOT_PREPARED")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> update(@PathVariable UUID id, @Valid @RequestBody PartBRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.updatePartB(id, r.toPartB(), ifMatch));
    }

    @Operation(summary = "Record the number the portal gave", description = "After the person generated the bill on the e-way bill portal. If-Match = the version. Needs sales.eway.manage.")
    @ApiResponse(responseCode = "200", description = "Recorded")
    @ApiResponse(responseCode = "400", description = "EWAY_NUMBER_INVALID, EWAY_GENERATED_DATE_INVALID, EWAY_VALID_UNTIL_INVALID")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, EWAY_NOT_PREPARED, EWAY_NUMBER_TAKEN")
    @PostMapping(path = "/{id}/generated", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> generated(@PathVariable UUID id, @Valid @RequestBody GeneratedRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.recordGenerated(id, r.ewbNo(), r.generatedOn(), r.validUntil(), ifMatch));
    }

    @Operation(summary = "Cancel a bill in Marunthagam", description = "Records that the bill was cancelled (on the portal, within 24 hours, by the person) or discarded. Frees the invoice. If-Match = the version. Needs sales.eway.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "EWAY_REASON_INVALID")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, EWAY_NOT_PREPARED")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.cancel(id, r.reason(), ifMatch));
    }

    @Operation(summary = "The portal's bulk-upload file (JSON) for prepared bills", description = "ids = 1 to " + EwayRules.BULK_MAX + " bill ids. A file for the person to upload on the e-way bill portal: Marunthagam files nothing. Audited. Needs sales.eway.manage.")
    @ApiResponse(responseCode = "200", description = "The JSON file")
    @ApiResponse(responseCode = "400", description = "EWAY_BULK_SIZE_INVALID")
    @ApiResponse(responseCode = "404", description = "EWAY_BILL_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "EWAY_NOT_PREPARED (a cancelled bill)")
    @GetMapping("/export")
    ResponseEntity<String> export(@RequestParam List<UUID> ids) {
        String body = service.export(ids);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"eway-bills.json\"").contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static ResponseEntity<Detail> ok(Detail d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Schema(name = "EwayPartB")
    record PartBRequest(@NotNull @Size(max = 10) String transportMode, @Size(max = 10) String vehicleType, @Size(max = 20) String vehicleNo, @Size(max = 15) String transporterGstin,
            @Size(max = 200) String transporterName, @Size(max = 30) String transDocNo, LocalDate transDocDate, @NotNull Integer distanceKm) {
        PartB toPartB() {
            return new PartB(transportMode, vehicleType, vehicleNo, transporterGstin, transporterName, transDocNo, transDocDate, distanceKm);
        }
    }

    @Schema(name = "EwayPrepareRequest")
    record PrepareRequest(@NotNull UUID invoiceId, @NotNull @Valid PartBRequest partB) {
    }

    @Schema(name = "EwayGeneratedRequest")
    record GeneratedRequest(@NotNull @Size(max = 20) String ewbNo, @NotNull LocalDate generatedOn, @NotNull LocalDate validUntil) {
    }

    @Schema(name = "EwayCancelRequest")
    record CancelRequest(@NotNull @Size(min = 1, max = 200) String reason) {
    }
}
