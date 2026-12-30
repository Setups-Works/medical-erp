package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.service.ItemExportService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The Medicine export (/masters/items/export, CAT-18). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.export")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemExportController {

    private final ItemExportService service;

    ItemExportController(ItemExportService service) {
        this.service = service;
    }

    @Operation(summary = "Download the medicines as a CSV or Excel file (same columns as the medicine import)",
            description = "The same filters as the list (q, manufacturerId, dosageForm, schedule, status; no paging). "
                    + "format CSV (default) or XLSX. The CSV is "
                    + "UTF-8 with a byte-order mark so Excel opens it; the header row is the import's column labels; "
                    + "sorted by name. A CSV cell starting with = + - @ gets a leading apostrophe; every Excel cell is text. "
                    + "Needs catalog.item.export. Written while read, so a large file is not held in memory.")
    @ApiResponse(responseCode = "200", description = "The file, filename medicines-yyyyMMdd.csv or .xlsx",
            content = { @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")),
                    @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "CATALOG_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping(path = "/export", produces = { "text/csv",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", MediaType.APPLICATION_JSON_VALUE })
    void exportItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 60) String dosageForm,
            @RequestParam(required = false) @Size(max = 10) String schedule,
            @RequestParam(defaultValue = "ACTIVE") ItemStatusFilter status,
            @RequestParam(defaultValue = "CSV") ItemExportService.Format format, HttpServletResponse response) {
        // Written straight to the response in this request's thread (the tenant is a thread-local), after the
        // service has checked filters and size; so an error is still a normal Problem Details answer.
        var request = new ItemExportService.Request(q, manufacturerId, dosageForm, schedule, status);
        service.export(request, format, (filename, contentType) -> {
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return response.getOutputStream();
        });
    }
}
