package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetRiderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetShiftRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetVehicleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetZoneRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RiderPerformanceResponse;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryFleetService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Riders, vehicles, shifts, delivery areas and rider performance (DLV-03). */
@Tag(name = "Delivery fleet")
@RestController
@RequestMapping(path = "/api/v1/sales/fleet", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.fleet.view")
class DeliveryFleetController {

    private final DeliveryFleetService service;

    DeliveryFleetController(DeliveryFleetService service) {
        this.service = service;
    }

    @GetMapping
    FleetResponse getFleet(@RequestParam(required = false) UUID branchId) {
        return service.fleet(branchId);
    }

    @GetMapping("/performance")
    List<RiderPerformanceResponse> getRiderPerformance(@RequestParam UUID branchId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.performance(branchId, from, to);
    }

    @RequiresPermission("sales.fleet.manage")
    @PostMapping(path = "/vehicles", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetVehicle(@RequestParam UUID branchId, @Valid @RequestBody FleetVehicleRequest r) {
        service.addVehicle(branchId, r);
    }

    @RequiresPermission("sales.fleet.manage")
    @PutMapping(path = "/vehicles/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetVehicle(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FleetVehicleRequest r) {
        service.updateVehicle(id, r, Versions.fromIfMatch(ifMatch));
    }

    @RequiresPermission("sales.fleet.manage")
    @PostMapping(path = "/shifts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetShift(@RequestParam UUID branchId, @Valid @RequestBody FleetShiftRequest r) {
        service.addShift(branchId, r);
    }

    @RequiresPermission("sales.fleet.manage")
    @PutMapping(path = "/shifts/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetShift(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FleetShiftRequest r) {
        service.updateShift(id, r, Versions.fromIfMatch(ifMatch));
    }

    @RequiresPermission("sales.fleet.manage")
    @PostMapping(path = "/zones", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetZone(@RequestParam UUID branchId, @Valid @RequestBody FleetZoneRequest r) {
        service.addZone(branchId, r);
    }

    @RequiresPermission("sales.fleet.manage")
    @PutMapping(path = "/zones/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetZone(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FleetZoneRequest r) {
        service.updateZone(id, r, Versions.fromIfMatch(ifMatch));
    }

    @RequiresPermission("sales.fleet.manage")
    @PostMapping(path = "/riders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetRider(@RequestParam UUID branchId, @Valid @RequestBody FleetRiderRequest r) {
        service.addRider(branchId, r);
    }

    @RequiresPermission("sales.fleet.manage")
    @PutMapping(path = "/riders/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetRider(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FleetRiderRequest r) {
        service.updateRider(id, r, Versions.fromIfMatch(ifMatch));
    }
}
