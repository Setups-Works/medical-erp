package com.setupsworks.marunthagam.modules.imports.web;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.imports.domain.ImportStatus;
import com.setupsworks.marunthagam.modules.imports.domain.RowStatus;
import com.setupsworks.marunthagam.modules.imports.service.ImportJobService;
import com.setupsworks.marunthagam.modules.imports.service.ImportJobService.Download;
import com.setupsworks.marunthagam.modules.imports.service.ImportJobService.ImportJobPage;
import com.setupsworks.marunthagam.modules.imports.service.ImportJobService.ImportJobView;
import com.setupsworks.marunthagam.modules.imports.service.ImportJobService.ImportRowPage;
import com.setupsworks.marunthagam.modules.imports.service.ImportJobService.ImportTypeView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Import centre (/admin/imports, ADM-06; PLT-16): bulk data imports as jobs. Permissions are checked in the service
 * ({@code imports.job.view} to read, {@code imports.job.manage} plus the type's own permission to change); the tenant
 * comes from the token only; another tenant's job is a 404.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad parameter with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/imports", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Data import", description = "Upload a CSV or Excel file, check it without writing anything, review the "
        + "errors, approve, and see every import as a job.")
class ImportController {

    private static final String TYPE = "[a-z][a-z0-9_]{1,29}";
    private static final String CSV = "text/csv";

    private final ImportJobService service;

    ImportController(ImportJobService service) {
        this.service = service;
    }

    @Operation(summary = "What can be imported: each type's columns, limits and the permission it needs")
    @ApiResponse(responseCode = "200", description = "The import types")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/types")
    List<ImportTypeView> listTypes() {
        return service.types();
    }

    @Operation(summary = "CSV template for a type: the column names and one example row")
    @ApiResponse(responseCode = "200", description = "text/csv", content = @Content(
            mediaType = CSV, schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_TYPE_UNKNOWN")
    @GetMapping(path = "/types/{type}/template", produces = CSV)
    ResponseEntity<byte[]> template(@PathVariable @Pattern(regexp = TYPE) String type) {
        return csv(service.template(type));
    }

    @Operation(summary = "Software whose exports can be read, and whether this business has it on (PLT-26)")
    @ApiResponse(responseCode = "200", description = "No items while the business setting is off")
    @GetMapping(path = "/sources")
    ImportJobService.ImportSourcesView sources() {
        return service.sources();
    }

    @Operation(summary = "Upload a file (multipart: type + file); it is checked in the background",
            description = "Accepts CSV (UTF-8) or Excel .xlsx, found from the content. The job comes back as UPLOADED; "
                    + "poll GET /{id} until it is VALIDATED. Nothing is written to your data yet.")
    @ApiResponse(responseCode = "202", description = "The job; ETag = its version")
    @ApiResponse(responseCode = "400", description = "FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED, IMPORTS_COLUMNS_MISSING, "
            + "IMPORTS_COLUMN_DUPLICATED, IMPORTS_TOO_MANY_ROWS, IMPORTS_FILE_EMPTY, IMPORTS_FILE_UNREADABLE, "
            + "IMPORTS_TYPE_UNKNOWN, IMPORTS_SOURCE_OFF, IMPORTS_SOURCE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "503", description = "IMPORTS_BUSY")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ImportJobView> upload(@Valid @ModelAttribute UploadForm form) throws IOException {
        ImportJobView job = service.upload(form.type(), form.file().getOriginalFilename(), form.file().getInputStream(),
                Boolean.TRUE.equals(form.createMissing()), form.source());
        return ResponseEntity.status(HttpStatus.ACCEPTED).header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    @Operation(summary = "Import jobs, newest first (page envelope)")
    @ApiResponse(responseCode = "200", description = "One page of jobs")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ImportJobPage listJobs(@RequestParam(required = false) @Size(max = 30) @Pattern(regexp = TYPE) String type,
            @RequestParam(required = false) ImportStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(type, status, page, size);
    }

    @Operation(summary = "One job with its counts, status and warnings",
            description = "ETag = the job's version; send it back in If-Match to approve or discard.")
    @ApiResponse(responseCode = "200", description = "The job")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_JOB_NOT_FOUND (also another business's job)")
    @GetMapping("/{id}")
    ResponseEntity<ImportJobView> getJob(@PathVariable UUID id) {
        ImportJobView job = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    @Operation(summary = "The rows of a job in file order, optionally only VALID, ERROR or CREATED (page envelope)")
    @ApiResponse(responseCode = "200", description = "One page of rows")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_JOB_NOT_FOUND")
    @GetMapping("/{id}/rows")
    ImportRowPage listRows(@PathVariable UUID id, @RequestParam(required = false) RowStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.rows(id, status, page, size);
    }

    @Operation(summary = "The error rows as a CSV: your columns plus an error column, ready to fix and upload again")
    @ApiResponse(responseCode = "200", description = "text/csv", content = @Content(
            mediaType = CSV, schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_JOB_NOT_FOUND")
    @GetMapping(path = "/{id}/errors", produces = CSV)
    ResponseEntity<byte[]> errors(@PathVariable UUID id) {
        return csv(service.errors(id));
    }

    @Operation(summary = "Approve: create the valid rows (error rows are skipped)",
            description = "If-Match: the job's version. Runs in the background in one transaction; poll GET /{id} "
                    + "until COMPLETED. Approving a job that is already COMMITTING or COMPLETED returns it again "
                    + "and creates nothing twice.")
    @ApiResponse(responseCode = "200", description = "Already COMPLETED: the same result")
    @ApiResponse(responseCode = "202", description = "Approved; being created")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_JOB_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "IMPORTS_STATE_CONFLICT (not VALIDATED), IMPORTS_NO_VALID_ROWS, "
            + "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/approve")
    ResponseEntity<ImportJobView> approve(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        ImportJobView job = service.approve(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.status("COMPLETED".equals(job.status()) ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    @Operation(summary = "Run the same file again as a new job (after fixing masters the errors pointed at)")
    @ApiResponse(responseCode = "202", description = "The new job (rerunOf = this one), being checked")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_JOB_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "IMPORTS_STATE_CONFLICT (still running)")
    @PostMapping("/{id}/rerun")
    ResponseEntity<ImportJobView> rerun(@PathVariable UUID id) {
        ImportJobView job = service.rerun(id);
        return ResponseEntity.status(HttpStatus.ACCEPTED).header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    @Operation(summary = "Give the job up (only before it is completed)",
            description = "If-Match: the job's version. UPLOADED, VALIDATED and FAILED jobs can be discarded; "
                    + "discarding a DISCARDED job returns it.")
    @ApiResponse(responseCode = "200", description = "The discarded job")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IMPORTS_JOB_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "IMPORTS_STATE_CONFLICT, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/discard")
    ResponseEntity<ImportJobView> discard(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        ImportJobView job = service.discard(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    /** The multipart form: {@code type} (an import type from GET /types) and the {@code file}. */
    record UploadForm(
            @NotBlank @Pattern(regexp = TYPE) @Schema(description = "Import type, for example items") String type,
            @NotNull @Schema(description = "CSV (UTF-8) or Excel .xlsx file") MultipartFile file,
            @Schema(description = "Create missing masters the type supports, after review (CAT-29)") Boolean createMissing,
            @Pattern(regexp = "^[a-z][a-z0-9_]{1,19}$") @Schema(description = "The software the file was exported from, from GET /sources (PLT-26)") String source) {
    }

    private static ResponseEntity<byte[]> csv(Download file) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(CSV + ";charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }
}
