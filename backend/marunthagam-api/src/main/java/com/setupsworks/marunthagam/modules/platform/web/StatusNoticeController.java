package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.repository.StatusStore.Notice;
import com.setupsworks.marunthagam.modules.platform.service.StatusNoticeService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Incidents and planned maintenance (ADM-16), Marunthagam staff only: platform.security.view / .manage, checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/status/notices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Status page", description = "Public service status; staff post incidents and maintenance.")
class StatusNoticeController {

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusNoticeCreate")
    record CreateRequest(
            @NotBlank(message = "Choose incident or maintenance.") @Size(max = 12) String kind,
            @NotBlank(message = "Enter a title.") @Size(min = 3, max = 120, message = "Use 3 to 120 characters.") String title,
            @NotBlank(message = "Choose the impact.") @Size(max = 5) String impact,
            Instant startsAt,
            Instant endsAt,
            Boolean published,
            @NotBlank(message = "Say what is happening.") @Size(min = 3, max = 1000, message = "Use 3 to 1000 characters.") String message) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusNoticeChange")
    record UpdateRequest(
            @NotBlank(message = "Enter a title.") @Size(min = 3, max = 120, message = "Use 3 to 120 characters.") String title,
            @NotBlank(message = "Choose the impact.") @Size(max = 5) String impact,
            Instant startsAt,
            Instant endsAt,
            Boolean published) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusUpdatePost")
    record PostUpdateRequest(
            @NotBlank(message = "Choose a state.") @Size(max = 13) String state,
            @NotBlank(message = "Say what changed.") @Size(min = 3, max = 1000, message = "Use 3 to 1000 characters.") String message) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusNoticeList")
    record NoticeList(List<Notice> items) {
    }

    private final StatusNoticeService notices;

    StatusNoticeController(StatusNoticeService notices) {
        this.notices = notices;
    }

    @GetMapping
    @Operation(summary = "Incidents and maintenance, published or not", description = "Marunthagam staff, platform.security.view. At most 200, newest first.")
    @ApiResponse(responseCode = "200", description = "The notices with their updates")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    NoticeList listStatusNotices() {
        return new NoticeList(notices.list());
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Record an incident or plan maintenance", description = "platform.security.manage. Publishing maintenance needs the notice period.")
    @ApiResponse(responseCode = "201", description = "Created; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, STATUS_KIND_UNKNOWN, STATUS_IMPACT_UNKNOWN, STATUS_SCHEDULE_REQUIRED, STATUS_SCHEDULE_ORDER, STATUS_DATE_FUTURE, STATUS_NOTICE_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    ResponseEntity<Notice> createStatusNotice(@Valid @RequestBody CreateRequest r) {
        Notice n = notices.create(r.kind(), r.title(), r.impact(), r.startsAt(), r.endsAt(), Boolean.TRUE.equals(r.published()), r.message());
        return versioned(HttpStatus.CREATED, n);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Change or publish a notice", description = "If-Match: the notice's version. Unpublish instead of deleting.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "STATUS_NOTICE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    ResponseEntity<Notice> updateStatusNotice(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateRequest r) {
        Notice n = notices.update(id, Versions.fromIfMatch(ifMatch), r.title(), r.impact(), r.startsAt(), r.endsAt(), Boolean.TRUE.equals(r.published()));
        return versioned(HttpStatus.OK, n);
    }

    @PostMapping(path = "/{id}/updates", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Post an update on a notice", description = "Moves an incident along (resolved closes it) or cancels a maintenance window. If-Match: the notice's version.")
    @ApiResponse(responseCode = "200", description = "Posted; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "STATUS_STATE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "STATUS_NOTICE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, STATUS_ALREADY_RESOLVED, STATUS_MAINTENANCE_ENDED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    ResponseEntity<Notice> postStatusUpdate(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PostUpdateRequest r) {
        return versioned(HttpStatus.OK, notices.addUpdate(id, Versions.fromIfMatch(ifMatch), r.state(), r.message()));
    }

    private static ResponseEntity<Notice> versioned(HttpStatus status, Notice n) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(n.version())).body(n);
    }
}
