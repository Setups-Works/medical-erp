package com.setupsworks.marunthagam.modules.identity.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.service.DataExitService;
import com.setupsworks.marunthagam.modules.identity.service.DataExitService.Certificate;
import com.setupsworks.marunthagam.modules.identity.service.DataExitService.CompleteBody;
import com.setupsworks.marunthagam.modules.identity.service.DataExitService.Download;
import com.setupsworks.marunthagam.modules.identity.service.DataExitService.ExitView;
import com.setupsworks.marunthagam.modules.identity.service.DataExitService.StartBody;
import com.setupsworks.marunthagam.modules.identity.service.DataExitService.Status;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Data residency and leaving Marunthagam (PLT-37, /admin/data). */
@RestController
@RequestMapping(path = "/api/v1/data-residency", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Data residency")
class DataResidencyController {

    record ExitRequestJson(UUID id, @Size(max = 500) String reason) {
    }

    record ExitCompleteJson(@Size(max = 200) String confirm) {
    }

    private final DataExitService service;

    private final com.setupsworks.marunthagam.modules.identity.service.BackupStatusService backupStatus;

    DataResidencyController(DataExitService service,
            com.setupsworks.marunthagam.modules.identity.service.BackupStatusService backupStatus) {
        this.backupStatus = backupStatus;
        this.service = service;
    }

    @Operation(operationId = "getDataResidency", summary = "Where the data lives, what the law makes the business keep, and the exit status", description = "Needs data.exit.view.")
    @GetMapping
    Status status() {
        return service.status();
    }

    @Operation(operationId = "requestExit", summary = "Ask to leave Marunthagam", description = "Needs data.exit.manage. The id makes a retry safe; the data can be erased only after the cooling-off period.")
    @PostMapping(path = "/exit", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ExitView request(@Valid @RequestBody ExitRequestJson body) {
        return service.request(new StartBody(body.id(), body.reason()));
    }

    @Operation(operationId = "cancelExit", summary = "Cancel an open request to leave", description = "Needs data.exit.manage.")
    @PostMapping("/exit/{id}/cancel")
    ExitView cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }

    @Operation(operationId = "takeExitExport", summary = "Build the full export (a ZIP of every export source)", description = "Needs data.exit.manage. Replaces an earlier copy.")
    @PostMapping("/exit/{id}/export")
    ExitView export(@PathVariable UUID id) {
        return service.export(id);
    }

    @Operation(operationId = "downloadExitExport", summary = "Download the full export", description = "Needs data.exit.manage.")
    @GetMapping(path = "/exit/{id}/export", produces = MediaType.ALL_VALUE)
    ResponseEntity<byte[]> download(@PathVariable UUID id) {
        return file(service.downloadExport(id));
    }

    @Operation(operationId = "downloadFullExport", summary = "Download everything the business holds (ZIP)", description = "Needs data.exit.manage.")
    @GetMapping(path = "/full-export", produces = MediaType.ALL_VALUE)
    ResponseEntity<byte[]> fullExport() {
        return file(service.fullExport());
    }

    @Operation(operationId = "getBackupStatus", summary = "When Marunthagam's backups last ran", description = "Needs data.exit.manage.")
    @GetMapping("/backups")
    com.setupsworks.marunthagam.modules.identity.service.BackupStatusService.Status backups() {
        return backupStatus.status();
    }

    @Operation(operationId = "completeExit", summary = "Erase the data and issue the deletion certificate", description = "Needs data.exit.manage, the full export, the end of the cooling-off period and the business name typed in.")
    @PostMapping(path = "/exit/{id}/complete", consumes = MediaType.APPLICATION_JSON_VALUE)
    Certificate complete(@PathVariable UUID id, @Valid @RequestBody ExitCompleteJson body) {
        return service.complete(id, new CompleteBody(body.confirm()));
    }

    @Operation(operationId = "getExitCertificate", summary = "The deletion certificate", description = "Needs data.exit.view.")
    @GetMapping("/exit/{id}/certificate")
    Certificate certificate(@PathVariable UUID id) {
        return service.certificate(id);
    }

    @Operation(operationId = "downloadExitCertificate", summary = "The deletion certificate as a PDF", description = "Needs data.exit.view.")
    @GetMapping(path = "/exit/{id}/certificate.pdf", produces = MediaType.ALL_VALUE)
    ResponseEntity<byte[]> certificatePdf(@PathVariable UUID id) {
        return file(service.certificatePdf(id));
    }

    private static ResponseEntity<byte[]> file(Download d) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, d.contentType()).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + d.fileName() + "\"").body(d.bytes());
    }
}
