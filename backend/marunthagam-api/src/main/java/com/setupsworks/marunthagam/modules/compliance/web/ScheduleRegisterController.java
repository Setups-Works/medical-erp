package com.setupsworks.marunthagam.modules.compliance.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterPageResponse;
import com.setupsworks.marunthagam.modules.compliance.service.ScheduleRegisterService;
import com.setupsworks.marunthagam.modules.compliance.service.ScheduleRegisterService.CsvFile;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Configured Schedule H / H1 / X register view and CSV download, built from captured prescriptions. Read only. */
@RestController
@RequestMapping(path = "/api/v1/compliance/registers", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.register.view")
@Tag(name = "Schedule registers", description = "Configured schedule register view from captured prescriptions; every read is purpose-logged.")
class ScheduleRegisterController {

    private static final String PURPOSES = "DISPENSING|CUSTOMER_REQUEST|LEGAL_INSPECTION|PHARMACY_AUDIT|OTHER";
    private static final String PURPOSE_MESSAGE = "Choose a purpose for viewing prescription data.";

    private final ScheduleRegisterService service;

    ScheduleRegisterController(ScheduleRegisterService service) {
        this.service = service;
    }

    @Operation(operationId = "listScheduleRegisterEntries", summary = "Schedule register entries with patient and prescriber details",
            description = "Needs compliance.register.view and a closed access purpose. Patient name and address are decrypted, "
                    + "one access event is stored per prescription shown, and one audit entry (counts, no patient data) is written.")
    @ApiResponse(responseCode = "200", description = "Page of register entries, newest prescription date first")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ACCESS_PURPOSE_INVALID, COMPLIANCE_REGISTER_SCHEDULE_INVALID, COMPLIANCE_DATE_RANGE_INVALID, COMPLIANCE_REGISTER_RANGE_TOO_LONG, COMPLIANCE_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_BRANCH_UNAVAILABLE")
    @GetMapping("/entries")
    RegisterPageResponse entries(@RequestParam @NotBlank(message = PURPOSE_MESSAGE) @Pattern(regexp = PURPOSES, message = PURPOSE_MESSAGE) String purpose,
            @RequestParam(required = false) @Size(max = 50, message = "The schedule code must be 50 characters or fewer.") String schedule,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100, message = "Search text must be 100 characters or fewer.") String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.entries(purpose, schedule, from, to, branchId, q, page, size);
    }

    @Operation(operationId = "downloadScheduleRegisterCsv", summary = "Download the filtered register as a CSV file",
            description = "The same filters and access rules as the entries endpoint, without paging; one row per drug. "
                    + "At most meno.compliance.register.export-max-rows entries.")
    @ApiResponse(responseCode = "200", description = "The file, filename schedule-h1-register-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ACCESS_PURPOSE_INVALID, COMPLIANCE_REGISTER_SCHEDULE_INVALID, COMPLIANCE_DATE_RANGE_INVALID, COMPLIANCE_REGISTER_RANGE_TOO_LONG, COMPLIANCE_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_REGISTER_EXPORT_TOO_LARGE, COMPLIANCE_BRANCH_UNAVAILABLE")
    @GetMapping(path = "/entries/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    ResponseEntity<byte[]> export(@RequestParam @NotBlank(message = PURPOSE_MESSAGE) @Pattern(regexp = PURPOSES, message = PURPOSE_MESSAGE) String purpose,
            @RequestParam(required = false) @Size(max = 50, message = "The schedule code must be 50 characters or fewer.") String schedule,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100, message = "Search text must be 100 characters or fewer.") String q) {
        CsvFile file = service.export(purpose, schedule, from, to, branchId, q);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store").body(file.bytes());
    }

    @Operation(operationId = "scheduleRegisterOptions", summary = "Schedules, branches and limits for the register page")
    @ApiResponse(responseCode = "200", description = "Choices and limits")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    RegisterOptionsResponse options() {
        return service.options();
    }
}
