package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockReservationReleaseRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockReservationRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAvailabilityPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAvailabilityResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockReservationOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockReservationPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockReservationResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockReservationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock reservations (/inventory/reservations, INV-17). */
@RestController
@RequestMapping(path = "/api/v1/stock-reservations", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock reservation", description = "Stock claimed for orders, held bills and by hand; available = on hand - reserved.")
class StockReservationController {

    private final StockReservationService service;

    StockReservationController(StockReservationService service) {
        this.service = service;
    }

    @Operation(operationId = "stockReservationOptions", summary = "Branches, source types and limits for the reservations screen")
    @RequiresPermission("inventory.reservation.view")
    @GetMapping("/options")
    StockReservationOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listStockReservations", summary = "Reservations, newest first, with on hand, reserved and available of each medicine",
            description = "Needs inventory.reservation.view; limited to the branches the person works at. status ACTIVE (default; a claim past its expiry date no longer counts) | RELEASED | ALL; "
                    + "sourceType HELD_BILL | SALES_ORDER | MANUAL; q searches medicine name, code and reference (2+ characters). available = on hand - reserved over every active claim of that medicine at the branch; "
                    + "overReserved is true when it is below 0 (orders and held bills reserve even beyond what is available).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = StockReservationPageResponse.class)))
    @ApiResponse(responseCode = "400", description = "INVENTORY_RESERVATION_STATUS_INVALID, INVENTORY_RESERVATION_SOURCE_INVALID, INVENTORY_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also a branch the person doesn't work at)")
    @RequiresPermission("inventory.reservation.view")
    @GetMapping
    StockReservationPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) String sourceType, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, sourceType, branchId, q, page, size);
    }

    @Operation(operationId = "listStockAvailability", summary = "Medicines with an active reservation: on hand, reserved, available")
    @RequiresPermission("inventory.reservation.view")
    @GetMapping("/availability")
    StockAvailabilityPageResponse availability(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.availability(branchId, q, page, size);
    }

    @Operation(operationId = "stockAvailabilityOf", summary = "On hand, reserved and available of one medicine at a branch")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = StockAvailabilityResponse.class)))
    @ApiResponse(responseCode = "404", description = "INVENTORY_RESERVATION_ITEM_NOT_FOUND")
    @RequiresPermission("inventory.reservation.view")
    @GetMapping("/availability/{itemId}")
    StockAvailabilityResponse availabilityOf(@PathVariable UUID itemId, @RequestParam UUID branchId) {
        return service.availabilityOf(branchId, itemId);
    }

    @Operation(operationId = "reserveStock", summary = "Reserve stock by hand",
            description = "Needs inventory.reservation.manage at a branch the person works at. Idempotency-Key makes a retry return the first reservation. Refused beyond what is available "
                    + "(409 INVENTORY_RESERVATION_EXCEEDS_AVAILABLE). expiresOn is optional, from today up to the configured days ahead. Moves no stock.")
    @ApiResponse(responseCode = "201", description = "Reserved", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = StockReservationResponse.class)))
    @ApiResponse(responseCode = "400", description = "INVENTORY_RESERVATION_QTY_INVALID, INVENTORY_RESERVATION_EXPIRY_INVALID, INVENTORY_RESERVATION_TEXT_INVALID, INVENTORY_RESERVATION_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_RESERVATION_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "INVENTORY_RESERVATION_EXCEEDS_AVAILABLE")
    @RequiresPermission("inventory.reservation.manage")
    @PostMapping
    ResponseEntity<StockReservationResponse> reserve(@RequestBody StockReservationRequest body, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        StockReservationResponse created = service.reserve(body, key);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(operationId = "releaseStockReservation", summary = "Release a manual reservation",
            description = "Needs inventory.reservation.manage; If-Match carries the version. Only a manual reservation can be released here; one held for an order or a held bill is released when that is cancelled or discarded.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = StockReservationResponse.class)))
    @ApiResponse(responseCode = "409", description = "INVENTORY_RESERVATION_NOT_ACTIVE, INVENTORY_RESERVATION_NOT_MANUAL, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.reservation.manage")
    @PostMapping("/{id}/release")
    StockReservationResponse release(@PathVariable UUID id, @RequestBody StockReservationReleaseRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return service.release(id, body.reason(), Versions.fromIfMatch(ifMatch));
    }
}
