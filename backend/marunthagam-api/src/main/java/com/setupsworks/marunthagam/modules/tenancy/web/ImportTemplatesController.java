package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplatesService;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplatesService.DownloadedWorkbook;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplatesService.TemplatesOverview;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplatesService.ValidationResultView;
import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Excel import templates API (PLT-32, PAGES.md §P /admin/imports/templates).
 * Generates .xlsx templates with grey hints, tooltips, defaults, STOP validations and a hidden locked
 * master-data sheet; validates uploaded workbooks by row number; exports failed rows only.
 */
@RestController
@RequestMapping(path = "/api/v1/imports", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Import templates", description = "Download smart Excel templates, dry-run validate uploads, and export failed rows.")
class ImportTemplatesController {

    private static final String VIEW = "imports.template.view";
    private static final String VALIDATE = "imports.template.validate";
    private static final MediaType XLSX = MediaType
            .parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ImportTemplatesService imports;
    private final PermissionChecker permissions;

    ImportTemplatesController(ImportTemplatesService imports, PermissionChecker permissions) {
        this.imports = imports;
        this.permissions = permissions;
    }

    @Operation(summary = "List import templates (columns, hints, tooltips, defaults, dropdown options) and recent jobs")
    @ApiResponse(responseCode = "200", description = "Templates and recent validation jobs")
    @GetMapping("/templates")
    TemplatesOverview listTemplates() {
        permissions.require(VIEW);
        return imports.overview();
    }

    @Operation(summary = "Download an Excel (.xlsx) import template")
    @ApiResponse(responseCode = "200", description = "Excel .xlsx template",
            content = @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "404", description = "TENANCY_IMPORT_TEMPLATE_UNKNOWN")
    @GetMapping(path = "/templates/{code}/download", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ResponseEntity<byte[]> downloadTemplate(@PathVariable String code) {
        permissions.require(VIEW);
        return xlsxResponse(imports.downloadTemplate(code));
    }

    @Operation(summary = "Dry-run validate a filled Excel (.xlsx) workbook and return row-numbered errors")
    @ApiResponse(responseCode = "200", description = "Row-level validation report")
    @ApiResponse(responseCode = "400", description = "TENANCY_IMPORT_FILE_INVALID, TENANCY_IMPORT_EMPTY, TENANCY_IMPORT_FILE_TOO_LARGE")
    @ApiResponse(responseCode = "404", description = "TENANCY_IMPORT_TEMPLATE_UNKNOWN")
    @PostMapping(path = "/templates/{code}/validate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ValidationResultView validateUpload(@PathVariable String code, @RequestPart("file") MultipartFile file) {
        permissions.require(VALIDATE);
        return imports.validateUpload(code, file);
    }

    @Operation(summary = "Download an Excel (.xlsx) workbook containing only the failed rows from a validation job")
    @ApiResponse(responseCode = "200", description = "Excel .xlsx workbook of failed rows",
            content = @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "404", description = "TENANCY_IMPORT_JOB_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_IMPORT_NO_FAILED_ROWS")
    @GetMapping(path = "/jobs/{jobId}/failed-rows", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ResponseEntity<byte[]> downloadFailedRows(@PathVariable UUID jobId) {
        permissions.require(VIEW);
        return xlsxResponse(imports.downloadFailedRows(jobId));
    }

    private static ResponseEntity<byte[]> xlsxResponse(DownloadedWorkbook file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX);
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.fileName()).build());
        return ResponseEntity.ok().headers(headers).body(file.bytes());
    }
}
