package com.setupsworks.marunthagam.modules.sales.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryFleetService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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
class DeliveryFleetController {

    private static final String MONEY = "[0-9]{1,7}(\\.[0-9]{1,2})?";
    private static final String TIME = "([01][0-9]|2[0-3]):[0-5][0-9]";

    @Schema(name = "FleetVehicleRequest")
    record VehicleRequest(@NotBlank(message = "Enter the name.") @Size(max = 60) String name,
            @NotBlank(message = "Choose the kind of vehicle.") @Size(max = 20) String kind,
            @Pattern(regexp = "|[A-Za-z0-9 -]{4,20}", message = "Enter a registration number like TN 09 AB 1234.") String registrationNo,
            LocalDate insuranceUntil, LocalDate pollutionUntil, Boolean active) {

        DeliveryFleetService.VehicleInput toInput() {
            return new DeliveryFleetService.VehicleInput(name, kind, registrationNo, insuranceUntil, pollutionUntil, active == null || active);
        }
    }

    @Schema(name = "FleetShiftRequest")
    record ShiftRequest(@NotBlank(message = "Enter the name.") @Size(max = 60) String name,
            @NotNull @Pattern(regexp = TIME, message = "Enter a time like 09:00.") String startsAt,
            @NotNull @Pattern(regexp = TIME, message = "Enter a time like 09:00.") String endsAt,
            @NotEmpty(message = "Choose at least one day.") @Size(max = 7) List<@NotNull @Min(1) @Max(7) Integer> days, Boolean active) {

        DeliveryFleetService.ShiftInput toInput() {
            return new DeliveryFleetService.ShiftInput(name, LocalTime.parse(startsAt), LocalTime.parse(endsAt), days, active == null || active);
        }
    }

    @Schema(name = "FleetZoneRequest")
    record ZoneRequest(@NotBlank(message = "Enter the name.") @Size(max = 60) String name,
            @NotEmpty(message = "Enter at least one PIN code.") @Size(max = 200, message = "Enter up to 200 PIN codes.") List<@NotNull @Pattern(regexp = "[1-9][0-9]{5}", message = "Enter 6-digit PIN codes.") String> pincodes,
            @NotNull(message = "Enter the charge, or 0.") @Pattern(regexp = MONEY, message = "Enter an amount.") String charge,
            @Pattern(regexp = MONEY, message = "Enter an amount.") String freeFrom, Boolean active) {

        DeliveryFleetService.ZoneInput toInput() {
            BigDecimal free = freeFrom == null ? null : new BigDecimal(freeFrom);
            return new DeliveryFleetService.ZoneInput(name, pincodes, new BigDecimal(charge), free == null || free.signum() == 0 ? null : free, active == null || active);
        }
    }

    @Schema(name = "FleetRiderRequest")
    record RiderRequest(@NotBlank(message = "Enter the name.") @Size(max = 100) String name,
            @NotNull @Pattern(regexp = "[6-9][0-9]{9}", message = "Enter a 10-digit mobile number.") String phone, UUID vehicleId,
            UUID shiftId, LocalDate licenceUntil, Boolean active) {

        DeliveryFleetService.RiderInput toInput() {
            return new DeliveryFleetService.RiderInput(name, phone, vehicleId, shiftId, licenceUntil, active == null || active);
        }
    }

    private final DeliveryFleetService service;

    DeliveryFleetController(DeliveryFleetService service) {
        this.service = service;
    }

    @GetMapping
    DeliveryFleetService.Fleet getFleet(@RequestParam(required = false) UUID branchId) {
        return service.fleet(branchId);
    }

    @GetMapping("/performance")
    List<DeliveryFleetService.Performance> getRiderPerformance(@RequestParam UUID branchId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.performance(branchId, from, to);
    }

    @PostMapping(path = "/vehicles", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetVehicle(@RequestParam UUID branchId, @Valid @RequestBody VehicleRequest r) {
        service.saveVehicle(null, branchId, null, r.toInput());
    }

    @PutMapping(path = "/vehicles/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetVehicle(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody VehicleRequest r) {
        service.saveVehicle(id, null, Versions.fromIfMatch(ifMatch), r.toInput());
    }

    @PostMapping(path = "/shifts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetShift(@RequestParam UUID branchId, @Valid @RequestBody ShiftRequest r) {
        service.saveShift(null, branchId, null, r.toInput());
    }

    @PutMapping(path = "/shifts/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetShift(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ShiftRequest r) {
        service.saveShift(id, null, Versions.fromIfMatch(ifMatch), r.toInput());
    }

    @PostMapping(path = "/zones", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetZone(@RequestParam UUID branchId, @Valid @RequestBody ZoneRequest r) {
        service.saveZone(null, branchId, null, r.toInput());
    }

    @PutMapping(path = "/zones/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetZone(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ZoneRequest r) {
        service.saveZone(id, null, Versions.fromIfMatch(ifMatch), r.toInput());
    }

    @PostMapping(path = "/riders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addFleetRider(@RequestParam UUID branchId, @Valid @RequestBody RiderRequest r) {
        service.saveRider(null, branchId, null, r.toInput());
    }

    @PutMapping(path = "/riders/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateFleetRider(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody RiderRequest r) {
        service.saveRider(id, null, Versions.fromIfMatch(ifMatch), r.toInput());
    }
}
