package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorRules;
import com.setupsworks.marunthagam.modules.compliance.service.DoctorService;
import com.setupsworks.marunthagam.modules.compliance.service.DoctorService.Doctor;
import com.setupsworks.marunthagam.modules.compliance.service.DoctorService.DoctorChange;
import com.setupsworks.marunthagam.modules.compliance.service.DoctorService.DoctorOptions;
import com.setupsworks.marunthagam.modules.compliance.service.DoctorService.DoctorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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

/** Doctor master (/masters/doctors, PTY-05, PTY-32). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/doctors", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Doctors", description = "The prescribing doctors a pharmacy records.")
class DoctorController {

    private final DoctorService service;

    DoctorController(DoctorService service) {
        this.service = service;
    }

    @Operation(summary = "Doctors by name (page envelope)", description = "q (2+ characters) finds names, registration "
            + "numbers, clinics and phones containing it (names starting with it first); active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of doctors")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_SEARCH_TOO_SHORT, COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    DoctorPage listDoctors(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "Choices for the doctor form", description = "The states, for the council and the address.")
    @ApiResponse(responseCode = "200", description = "The choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    DoctorOptions getDoctorOptions() {
        return service.options();
    }

    @Operation(summary = "Add a doctor", description = "Only the name is required. Registration number and state "
            + "council come together and must be free together. An address needs line 1, PIN, state and city.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_DOCTOR_REGISTRATION_TAKEN")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE, "
            + "COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE, COMPLIANCE_STATE_UNKNOWN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Doctor> createDoctor(@Valid @RequestBody DoctorRequest r) {
        Doctor d = service.create(r.change(true, 0));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Change a doctor (whole set of values)", description = "If-Match: its version. Saving without "
            + "changes keeps the version. Never deleted: make the doctor inactive (active = false).")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_DOCTOR_NOT_FOUND (also another tenant's doctor)")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_DOCTOR_REGISTRATION_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE, "
            + "COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE, COMPLIANCE_STATE_UNKNOWN")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Doctor> updateDoctor(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DoctorRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        Doctor d = service.update(id, r.change(r.active() == null || r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    /** Limits follow the doctor table (V202612081200). {@code active} is read on change only. */
    record DoctorRequest(
            @NotBlank(message = "Enter the doctor's name.")
            @Size(max = 200, message = "Keep the name under 200 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String name,
            @Size(max = 100, message = "Keep the qualification under 100 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String qualification,
            @Size(max = 40, message = "Keep the registration number under 40 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String regNo,
            @Size(max = 2) String councilState,
            @Size(max = 100, message = "Keep the specialisation under 100 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String specialisation,
            @Size(max = 200, message = "Keep the clinic name under 200 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String clinic,
            @Pattern(regexp = DoctorRules.PHONE_PATTERN, message = DoctorRules.PHONE_MESSAGE) String phone,
            @Size(max = 200, message = "Keep the address line under 200 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String line1,
            @Size(max = 200, message = "Keep the address line under 200 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String line2,
            @Pattern(regexp = DoctorRules.PIN_PATTERN, message = DoctorRules.PIN_MESSAGE) String pincode,
            @Size(max = 2) String stateCode,
            @Size(max = 100, message = "Keep the district under 100 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String district,
            @Size(max = 100, message = "Keep the city under 100 characters.")
            @Pattern(regexp = DoctorRules.TEXT_PATTERN, message = DoctorRules.TEXT_MESSAGE) String city,
            Boolean active) {

        DoctorChange change(boolean isActive, long version) {
            return new DoctorChange(name, qualification, regNo, councilState, specialisation, clinic, phone, line1,
                    line2, pincode, stateCode, district, city, isActive, version);
        }
    }
}
