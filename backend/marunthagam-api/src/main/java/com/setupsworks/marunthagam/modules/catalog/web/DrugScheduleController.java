package com.setupsworks.marunthagam.modules.catalog.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateDrugScheduleRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugScheduleListResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugScheduleResponse;
import com.setupsworks.marunthagam.modules.catalog.service.DrugScheduleService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Drug classification (/masters/schedules, CAT-03). Permission checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/drug-schedules", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.schedule.manage")
@Tag(name = "Drug schedules", description = "The drug schedules and the rules the pharmacy has recorded for each.")
class DrugScheduleController {

    private final DrugScheduleService service;

    DrugScheduleController(DrugScheduleService service) {
        this.service = service;
    }

    @Operation(summary = "Every drug schedule with what has been recorded for it",
            description = "Null values mean not confirmed yet; Marunthagam ships no statutory values. itemCount = medicines "
                    + "classified under the schedule; unclassifiedItemCount = medicines with no schedule yet. "
                    + "Not paged: there are a handful of schedules.")
    @ApiResponse(responseCode = "200", description = "The schedules")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    DrugScheduleListResponse listDrugSchedules() {
        return service.list();
    }

    @Operation(summary = "Record the rules of one schedule (whole set of values)",
            description = "If-Match: the schedule's version (0 while nothing is recorded). A missing value means not "
                    + "confirmed yet. Saving without changes keeps the version. Nothing here blocks a sale yet.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_SCHEDULE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DrugScheduleResponse> updateDrugSchedule(@PathVariable @Size(max = 50) String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateDrugScheduleRequest request) {
        DrugScheduleResponse schedule = service.update(code, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(schedule.version())).body(schedule);
    }
}
