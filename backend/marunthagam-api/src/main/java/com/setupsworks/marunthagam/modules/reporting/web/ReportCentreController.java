package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.ReportCentreService;
import com.setupsworks.marunthagam.modules.reporting.service.ReportCentreService.Centre;
import com.setupsworks.marunthagam.modules.reporting.service.ReportCentreService.Filter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The Reports centre (RPT-13). Any signed-in person; each report appears only with the permission it names. Tenant and person come from the token. */
@RestController
@RequestMapping(path = "/api/v1/report-centre", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Reports centre", description = "The report catalogue for the signed-in person, their favourites, "
        + "recently opened reports and saved filters.")
class ReportCentreController {

    record SavedFilterRequest(@NotNull(message = "Choose a report.") @Size(max = 40, message = "Choose a report.") String reportCode,
            @NotNull(message = "Enter a name.") @Size(max = 60, message = "Use at most 60 characters.") String name,
            LocalDate from, LocalDate to,
            @Size(max = 100, message = "Use at most 100 characters.") String search) {
    }

    private final ReportCentreService service;

    ReportCentreController(ReportCentreService service) {
        this.service = service;
    }

    @Operation(summary = "The Reports centre", description = "Reports this person may open (grouped by `group`), "
            + "with favourite marks, up to 8 recently opened reports (newest first) and saved filters.")
    @ApiResponse(responseCode = "200", description = "The centre")
    @GetMapping
    Centre getReportCentre() {
        return service.centre();
    }

    @Operation(summary = "Mark a favourite", description = "Repeating it changes nothing.")
    @ApiResponse(responseCode = "204", description = "Marked")
    @ApiResponse(responseCode = "404", description = "REPORTING_REPORT_UNKNOWN (also when the person may not open it)")
    @PutMapping("/favourites/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addReportFavourite(@PathVariable String code) {
        service.favourite(code, true);
    }

    @Operation(summary = "Remove a favourite", description = "Repeating it changes nothing.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "404", description = "REPORTING_REPORT_UNKNOWN")
    @DeleteMapping("/favourites/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeReportFavourite(@PathVariable String code) {
        service.favourite(code, false);
    }

    @Operation(summary = "Note that a report was opened", description = "Keeps the 8 most recent per person.")
    @ApiResponse(responseCode = "204", description = "Noted")
    @ApiResponse(responseCode = "404", description = "REPORTING_REPORT_UNKNOWN")
    @PostMapping("/recent/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void noteReportOpened(@PathVariable String code) {
        service.opened(code);
    }

    @Operation(summary = "Save a filter", description = "Only what the report reads: date range (from / to) and "
            + "search. At least one is needed. The name is unique per person and report; 20 per report.")
    @ApiResponse(responseCode = "201", description = "Saved")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, REPORTING_FILTER_NAME_INVALID, "
            + "REPORTING_FILTER_SEARCH_INVALID, REPORTING_FILTER_NOT_SUPPORTED, REPORTING_FILTER_EMPTY, "
            + "REPORTING_RANGE_INVALID")
    @ApiResponse(responseCode = "404", description = "REPORTING_REPORT_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "REPORTING_FILTER_NAME_TAKEN, REPORTING_FILTER_LIMIT")
    @PostMapping(path = "/saved-filters", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Filter saveReportFilter(@Valid @RequestBody SavedFilterRequest r) {
        return service.saveFilter(r.reportCode(), r.name(), r.from(), r.to(), r.search());
    }

    @Operation(summary = "Delete a saved filter", description = "Only your own.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "REPORTING_FILTER_NOT_FOUND")
    @DeleteMapping("/saved-filters/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteReportFilter(@PathVariable UUID id) {
        service.deleteFilter(id);
    }
}
