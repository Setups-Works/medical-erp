package com.setupsworks.marunthagam.modules.tenancy.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.service.PeriodLockService;
import com.setupsworks.marunthagam.modules.tenancy.service.PeriodLockService.LockView;
import com.setupsworks.marunthagam.modules.tenancy.service.PeriodLockService.Locks;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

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

/** Period lock (PLT-23). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/period-locks", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Period lock", description = "Close a date range of a company's books: no posting, back-dating or reversal into it.")
class PeriodLockController {

    @Schema(name = "PeriodLockRequest")
    record LockRequest(UUID companyId, LocalDate fromDate, LocalDate toDate, String note) {
    }

    @Schema(name = "PeriodUnlockRequest")
    record UnlockRequest(String reason) {
    }

    private final PeriodLockService service;

    PeriodLockController(PeriodLockService service) {
        this.service = service;
    }

    @Operation(operationId = "listPeriodLocks", summary = "The locks of the business's companies, newest period first, with the companies to choose from",
            description = "Needs tenancy.periodlock.view. companyId and status (LOCKED, UNLOCKED, ALL) narrow it. An unlocked lock stays as history.")
    @GetMapping
    Locks list(@RequestParam(required = false) UUID companyId, @RequestParam(required = false) String status) {
        return service.list(companyId, status);
    }

    @Operation(operationId = "lockPeriod", summary = "Lock a date range of a company's books",
            description = "Needs tenancy.periodlock.manage. From not after To, To not after today, at most 366 days (configuration), no overlap with a range that is still locked. 400 PERIOD_LOCK_COMPANY_INVALID / RANGE_INVALID / FUTURE / TOO_LONG / NOTE_INVALID; 409 PERIOD_LOCK_OVERLAP.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LockView> lock(@RequestBody LockRequest r) {
        LockView l = service.lock(r.companyId(), r.fromDate(), r.toDate(), r.note());
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/api/v1/period-locks/" + l.id())).header(HttpHeaders.ETAG, Versions.etag(l.version())).body(l);
    }

    @Operation(operationId = "unlockPeriod", summary = "Unlock a locked range, with a reason",
            description = "Needs tenancy.periodlock.unlock. If-Match = the version. A reason of 3 to 200 characters; the row stays as history and the unlock is audited. 409 PERIOD_LOCK_NOT_LOCKED.")
    @PostMapping(path = "/{id}/unlock", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LockView> unlock(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody UnlockRequest r) {
        LockView l = service.unlock(id, r.reason(), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(l.version())).body(l);
    }
}
