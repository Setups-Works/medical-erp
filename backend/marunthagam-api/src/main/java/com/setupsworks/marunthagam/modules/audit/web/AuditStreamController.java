package com.setupsworks.marunthagam.modules.audit.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.service.AuditStreamService;
import com.setupsworks.marunthagam.modules.audit.service.AuditStreamService.AuditStreamCreated;
import com.setupsworks.marunthagam.modules.audit.service.AuditStreamService.AuditStreamView;
import com.setupsworks.marunthagam.modules.audit.service.AuditStreamService.AuditStreamInput;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

/** Streaming the audit log to a security tool (ADM-18). Needs {@code audit.stream.manage}; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/audit-stream-endpoints", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Audit", description = "Who changed what and when: the append-only audit trail.")
class AuditStreamController {

    /** Same rules as the Zod schema: a name, and a web address (the service checks it is reachable and public). */
    record AuditStreamRequest(@NotBlank @Size(max = 80) String label, @NotBlank @Size(max = 500) String url,
            Boolean enabled) {
    }

    private final AuditStreamService service;

    AuditStreamController(AuditStreamService service) {
        this.service = service;
    }

    @Operation(summary = "The business's audit streams")
    @ApiResponse(responseCode = "200", description = "Streams with their delivery state; secrets are never listed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    List<AuditStreamView> listAuditStreams() {
        return service.list();
    }

    @Operation(summary = "Start streaming the audit log to an address",
            description = "Posts new entries, signed, from now on. The signing secret is in the response once.")
    @ApiResponse(responseCode = "201", description = "AuditStreamCreated; secret shown once")
    @ApiResponse(responseCode = "400", description = "AUDIT_STREAM_URL_INVALID, field errors")
    @ApiResponse(responseCode = "409", description = "AUDIT_STREAM_LABEL_TAKEN")
    @ApiResponse(responseCode = "503", description = "AUDIT_STREAM_NOT_CONFIGURED")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AuditStreamCreated createAuditStream(@Valid @RequestBody AuditStreamRequest body) {
        return service.create(new AuditStreamInput(body.label(), body.url(), null));
    }

    @Operation(summary = "Change a stream's name, address, or switch it on or off")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "AUDIT_STREAM_NOT_FOUND")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    AuditStreamView updateAuditStream(@PathVariable UUID id, @Valid @RequestBody AuditStreamRequest body) {
        return service.update(id, new AuditStreamInput(body.label(), body.url(), body.enabled()));
    }

    @Operation(summary = "Make a new signing secret (the old one stops working at once)")
    @ApiResponse(responseCode = "200", description = "New secret, shown once")
    @ApiResponse(responseCode = "404", description = "AUDIT_STREAM_NOT_FOUND")
    @PostMapping("/{id}/rotate-secret")
    AuditStreamCreated rotateAuditStreamSecret(@PathVariable UUID id) {
        return service.rotateSecret(id);
    }

    @Operation(summary = "Stop and remove a stream")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "404", description = "AUDIT_STREAM_NOT_FOUND")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAuditStream(@PathVariable UUID id) {
        service.delete(id);
    }
}
