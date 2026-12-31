package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.ChallanParcelsRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanParcelsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PodPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ShipmentPageResponse;
import com.setupsworks.marunthagam.modules.sales.service.ChallanParcelService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Parcels and packing slips of a delivery challan and the POD register (WHS-20). The permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/delivery-challans", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.challan.view")
@Tag(name = "Challan parcels", description = "Which medicine goes in which case of a challan (packing slip per case) and the delivery acknowledgement register.")
class ChallanParcelController {

    private final ChallanParcelService service;

    ChallanParcelController(ChallanParcelService service) {
        this.service = service;
    }

    @Operation(operationId = "getChallanParcels", summary = "The cases of a challan with what is in each, and what is not yet in a case",
            description = "Needs sales.challan.view. This is the data of the packing slip per case. ETag = the challan version.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND (also another tenant's challan)")
    @GetMapping("/{id}/parcels")
    ResponseEntity<ChallanParcelsResponse> get(@PathVariable UUID id) {
        ChallanParcelsResponse p = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    @Operation(operationId = "setChallanParcels", summary = "Set the cases of a packed challan",
            description = "Needs sales.challan.manage. Replaces the earlier cases (1 to 999; each holds at least one line; weight in kg optional; the pieces of a line over all cases may not pass its quantity plus free "
                    + "quantity). Only while PACKED. If-Match = the version; the challan's parcel count follows.")
    @ApiResponse(responseCode = "200", description = "Set; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SALES_PARCEL_COUNT_INVALID, SALES_PARCEL_EMPTY, SALES_PARCEL_LINE_INVALID, SALES_PARCEL_LINE_DUPLICATE, SALES_PARCEL_QTY_INVALID, SALES_PARCEL_WEIGHT_INVALID, SALES_PARCEL_NOTE_INVALID")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_CHALLAN_NOT_PACKED")
    @ApiResponse(responseCode = "422", description = "SALES_PARCEL_QTY_EXCEEDED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("sales.challan.manage")
    @PutMapping(path = "/{id}/parcels", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChallanParcelsResponse> set(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody ChallanParcelsRequest body) {
        ChallanParcelsResponse p = service.replace(id, body, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    @Operation(operationId = "trackShipments", summary = "Shipment tracking: where every challan stands and for how long",
            description = "Needs sales.challan.view. stage PACKED (waiting to leave), DISPATCHED (in transit), DELIVERED, or OPEN (default: packed and in transit); lateOnly = only those open for lateAfterDays or more "
                    + "(configuration meno.sales.challan.late-after-days, default 3); q matches challan, order, customer or L.R. (2+ letters). Open ones come longest-waiting first. The summary counts every stage, not just the page.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "SALES_TRACK_STAGE_INVALID, SALES_TRACK_SEARCH_TOO_SHORT")
    @GetMapping("/tracking")
    ShipmentPageResponse track(@RequestParam(required = false) String stage, @RequestParam(defaultValue = "false") boolean lateOnly, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.track(stage, lateOnly, q, page, size);
    }

    @Operation(operationId = "podReport", summary = "Delivery acknowledgement (POD) register",
            description = "Needs sales.challan.view. Dispatched challans: AWAITING (not yet acknowledged, oldest first, days = days since dispatch) or DELIVERED (who received them and when, days = days taken). state AWAITING, DELIVERED or ALL "
                    + "(default); customerId and the challan date range narrow it. The summary counts every challan, not just the page.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "SALES_POD_STATE_INVALID, SALES_POD_DATE_RANGE_INVALID")
    @GetMapping("/pod-report")
    PodPageResponse pod(@RequestParam(required = false) String state, @RequestParam(required = false) UUID customerId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.pod(state, customerId, from, to, page, size);
    }
}
