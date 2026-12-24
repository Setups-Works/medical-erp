package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkStatus;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.service.BulkUpdateService;
import com.setupsworks.marunthagam.modules.catalog.service.BulkUpdateService.BulkFilter;
import com.setupsworks.marunthagam.modules.catalog.service.BulkUpdateService.BulkJobPage;
import com.setupsworks.marunthagam.modules.catalog.service.BulkUpdateService.BulkJobView;
import com.setupsworks.marunthagam.modules.catalog.service.BulkUpdateService.BulkPreview;
import com.setupsworks.marunthagam.modules.catalog.service.BulkUpdateService.BulkRequest;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.StatusFilter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Master bulk update (/masters/bulk-update, PLT-25): preview a change to many medicines, start it, and approve or
 * reject the large ones. Permissions are checked in the service; the tenant is from the token only.
 */
// No @Validated, like ItemController: Spring MVC's own parameter validation answers a bad page / size with a 400.
@RestController
@RequestMapping(path = "/api/v1/bulk-updates", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Bulk update", description = "Change a few fields of many medicines at once, with preview and approval.")
class BulkUpdateController {

    private final BulkUpdateService service;

    BulkUpdateController(BulkUpdateService service) {
        this.service = service;
    }

    @Operation(summary = "Preview a bulk change (writes nothing)",
            description = "filter = the Medicine list's filters. changes = field name to the new value (blank or null "
                    + "clears it); allowed: hsnCode, brand, dosageForm. affectedCount counts only medicines that would "
                    + "really change; unchangedCount already have the value. Send affectedCount back as expectedCount.")
    @ApiResponse(responseCode = "200", description = "What would change, and a sample")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (errors[] per field), "
            + "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "BULK_FIELD_NOT_ALLOWED, BULK_ENTITY_NOT_SUPPORTED, "
            + "BULK_NOTHING_TO_CHANGE, BULK_TOO_MANY")
    @PostMapping(path = "/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    BulkPreview preview(@Valid @RequestBody PreviewRequest r) {
        return service.preview(r.toRequest());
    }

    @Operation(summary = "Start a bulk change",
            description = "Up to the approval threshold the change is applied at once (status APPLIED). More waits as "
                    + "PENDING_APPROVAL and changes nothing until a different person approves it. expectedCount is "
                    + "the previewed affectedCount; if the live count differs nothing is written.")
    @ApiResponse(responseCode = "201", description = "The job; ETag = its version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, CATALOG_SEARCH_TOO_SHORT, "
            + "CATALOG_SCHEDULE_UNKNOWN")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "BULK_SELECTION_CHANGED")
    @ApiResponse(responseCode = "422", description = "BULK_FIELD_NOT_ALLOWED, BULK_ENTITY_NOT_SUPPORTED, "
            + "BULK_NOTHING_TO_CHANGE, BULK_TOO_MANY")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BulkJobView> create(@Valid @RequestBody CreateRequest r) {
        BulkJobView job = service.create(r.toRequest(), r.expectedCount());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(job.version()))
                .body(job);
    }

    @Operation(operationId = "listBulkUpdates", summary = "Bulk updates, newest first (page envelope)")
    @ApiResponse(responseCode = "200", description = "One page of jobs")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BulkJobPage list(@RequestParam(required = false) BulkStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.list(status, page, size);
    }

    @Operation(summary = "One bulk update", description = "ETag = the job's version; send it back in If-Match.")
    @ApiResponse(responseCode = "200", description = "The job")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "BULK_JOB_NOT_FOUND (also another tenant's job)")
    @GetMapping("/{id}")
    ResponseEntity<BulkJobView> get(@PathVariable UUID id) {
        BulkJobView job = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    @Operation(summary = "Approve a waiting bulk update",
            description = "A different person than its creator, with catalog.bulk.approve. The live count is checked "
                    + "again, then the medicines are changed in one transaction. If-Match: the job's version.")
    @ApiResponse(responseCode = "200", description = "The applied job; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_IF_MATCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "BULK_JOB_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, BULK_JOB_NOT_PENDING, "
            + "BULK_SELECTION_CHANGED (the job stays waiting)")
    @ApiResponse(responseCode = "422", description = "BULK_SELF_APPROVAL_NOT_ALLOWED, BULK_TOO_MANY")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/approve")
    ResponseEntity<BulkJobView> approve(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        BulkJobView job = service.approve(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    @Operation(summary = "Reject a waiting bulk update",
            description = "Same rules as approve. Nothing is changed. The reason (up to 200 characters) is optional.")
    @ApiResponse(responseCode = "200", description = "The rejected job; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_IF_MATCH_INVALID, COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "BULK_JOB_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, BULK_JOB_NOT_PENDING")
    @ApiResponse(responseCode = "422", description = "BULK_SELF_APPROVAL_NOT_ALLOWED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/reject")
    ResponseEntity<BulkJobView> reject(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody(required = false) RejectRequest r) {
        BulkJobView job = service.reject(id, Versions.fromIfMatch(ifMatch), r == null ? null : r.reason());
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(job.version())).body(job);
    }

    /** The Medicine list's filters; limits follow the list's own parameters. */
    record FilterRequest(
            @Size(max = 100) String q,
            UUID manufacturerId,
            @Size(max = ItemFieldRules.DOSAGE_FORM_MAX) String dosageForm,
            @Size(max = ItemFieldRules.SCHEDULE_MAX) String schedule,
            StatusFilter status) {

        BulkFilter toFilter() {
            return new BulkFilter(q, manufacturerId, dosageForm, schedule, status);
        }
    }

    /** {@code changes}: field name to new value; each value is checked against the Edit medicine form's rules. */
    record PreviewRequest(
            @NotBlank @Size(max = 30) String entity,
            @Valid FilterRequest filter,
            @NotEmpty Map<String, String> changes) {

        BulkRequest toRequest() {
            return new BulkRequest(entity, filter == null ? null : filter.toFilter(), changes);
        }
    }

    record CreateRequest(
            @NotBlank @Size(max = 30) String entity,
            @Valid FilterRequest filter,
            @NotEmpty Map<String, String> changes,
            @NotNull @Min(1) Integer expectedCount) {

        BulkRequest toRequest() {
            return new BulkRequest(entity, filter == null ? null : filter.toFilter(), changes);
        }
    }

    record RejectRequest(@Size(max = 200) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String reason) {
    }
}
