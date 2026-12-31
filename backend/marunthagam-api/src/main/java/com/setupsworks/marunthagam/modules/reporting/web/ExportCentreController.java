package com.setupsworks.marunthagam.modules.reporting.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService.CreateRequest;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService.Download;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService.FieldView;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService.JobPage;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService.JobView;
import com.setupsworks.marunthagam.modules.reporting.service.ExportCentreService.Options;
import com.setupsworks.marunthagam.modules.reporting.service.ExportScheduleService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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

/** Export centre (/admin/exports; RPT-11, ADM-07, SEC-11). Permissions are checked in the services; the tenant and the person come from the token only; another tenant's job or schedule is a 404. */
@RestController
@RequestMapping(path = "/api/v1/exports", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Export centre", description = "Exports as jobs: reports and masters in CSV, Excel or PDF, watermarked, restricted data by approval, and reports emailed on a schedule.")
class ExportCentreController {

    private final ExportCentreService service;
    private final ExportScheduleService schedules;

    ExportCentreController(ExportCentreService service, ExportScheduleService schedules) {
        this.service = service;
        this.schedules = schedules;
    }

    @Operation(operationId = "getExportOptions", summary = "What can be exported, in which formats, and what each needs", description = "Needs reporting.export.view. Each source says its filters, its data class and whether the signed-in person needs approval for it.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listExportFieldClasses", summary = "The data class of each classed field (SEC-11)", description = "Needs reporting.export.view. A field that is not listed is internal.")
    @GetMapping("/fields")
    List<FieldView> fields() {
        return service.fields();
    }

    @Operation(operationId = "listExportJobs", summary = "Exports, newest first", description = "Needs reporting.export.view. Your own; everyone's with reporting.export.manage. A kept file past its days reads EXPIRED.")
    @GetMapping
    JobPage jobs(@RequestParam(required = false) String status, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.jobs(status, page, size);
    }

    @Operation(operationId = "createExport", summary = "Ask for an export",
            description = "Needs reporting.export.run and the source's own permission. The id is made by the client: repeating the call returns the same job. Restricted data waits for approval (status PENDING_APPROVAL); otherwise the file is made now (READY) or the job FAILED with a reason.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    JobView create(@RequestBody CreateRequest request) {
        return service.create(request);
    }

    @Operation(operationId = "getExportJob", summary = "One export")
    @GetMapping("/{id}")
    JobView job(@PathVariable UUID id) {
        return service.job(id);
    }

    @Operation(operationId = "runExportJob", summary = "Make the file of an approved export", description = "Only the person who asked, once the approver said yes.")
    @PostMapping("/{id}/run")
    JobView run(@PathVariable UUID id) {
        return service.run(id);
    }

    @Operation(operationId = "cancelExportJob", summary = "Cancel an export that is waiting for approval or to run")
    @PostMapping("/{id}/cancel")
    JobView cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }

    @Operation(operationId = "downloadExportFile", summary = "Download the file of a finished export", description = "The person who asked, or reporting.export.manage. Audited. 410 EXPORT_EXPIRED once the kept days have passed.")
    @ApiResponse(responseCode = "200", description = "The file", content = @Content(mediaType = "application/octet-stream", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/{id}/file", produces = MediaType.ALL_VALUE)
    ResponseEntity<byte[]> file(@PathVariable UUID id) {
        Download d = service.download(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(d.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName()).build().toString()).header("Cache-Control", "no-store").body(d.bytes());
    }

    @Operation(operationId = "listExportSchedules", summary = "Reports emailed on a schedule", description = "Needs reporting.export.view. Your own; everyone's with reporting.export.manage.")
    @GetMapping("/schedules")
    List<ExportScheduleService.View> schedules() {
        return schedules.list();
    }

    @Operation(operationId = "createExportSchedule", summary = "Email a report on a schedule", description = "Needs reporting.export.schedule. The id is made by the client. Restricted data can't be scheduled (422 EXPORT_SCHEDULE_RESTRICTED).")
    @PostMapping(path = "/schedules", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ExportScheduleService.View createSchedule(@RequestBody ExportScheduleService.Request request) {
        return schedules.create(request);
    }

    @Operation(operationId = "updateExportSchedule", summary = "Change or pause a schedule", description = "Send the version in If-Match. The report itself can't be changed: make a new schedule.")
    @PutMapping(path = "/schedules/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ExportScheduleService.View updateSchedule(@PathVariable UUID id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody ExportScheduleService.Request request) {
        return schedules.update(id, Versions.fromIfMatch(ifMatch), request);
    }

    @Operation(operationId = "deleteExportSchedule", summary = "Remove a schedule")
    @DeleteMapping("/schedules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSchedule(@PathVariable UUID id) {
        schedules.delete(id);
    }
}
