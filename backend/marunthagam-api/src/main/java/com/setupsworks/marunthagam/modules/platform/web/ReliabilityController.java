package com.setupsworks.marunthagam.modules.platform.web;

import java.util.List;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.CopyRequest;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.CopyView;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.DrillRequest;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.DrillView;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.MeasurementsRequest;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.Overview;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.PitrRequest;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.PitrView;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.SettingRequest;
import com.setupsworks.marunthagam.modules.platform.service.ReliabilityService.SettingView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Reliability (/platform/reliability, PLT-41, PLT-43, SEC-15). Marunthagam staff only. */
@RestController
@RequestMapping(path = "/api/v1/platform/reliability", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Reliability", description = "Marunthagam staff only: recovery targets, backups and their copies, restore drills and performance budgets.")
class ReliabilityController {

    record SettingJson(Integer intValue, @Size(max = 60) String textValue) {
    }

    record CopyJson(java.util.UUID id, java.util.UUID backupRunId, @Size(max = 40) String region, boolean encrypted, @Size(max = 80) String keyRef, java.time.Instant immutableUntil, boolean deletionProtected, boolean separateCredentials, java.time.Instant verifiedAt) {
    }

    record DrillJson(java.util.UUID id, java.util.UUID backupRunId, java.time.Instant startedAt, java.time.Instant finishedAt, boolean passed, @Size(max = 300) String note) {
    }

    record PitrJson(java.time.Instant earliestRestorePoint, Integer archiveLagMinutes) {
    }

    record MeasurementJson(java.util.UUID id, @Size(max = 30) String code, Double valueMs, java.time.Instant measuredAt) {
    }

    record MeasurementsJson(@Size(max = 10) String source, @Size(max = 60) String buildRef, @Size(max = 20) List<MeasurementJson> items) {
    }

    record Saved(int saved) {
    }

    private final ReliabilityService service;

    ReliabilityController(ReliabilityService service) {
        this.service = service;
    }

    @Operation(summary = "Recovery, backups and their copies, drills, and performance budgets at a glance", description = "Needs platform.reliability.view.")
    @GetMapping
    Overview overview() {
        return service.overview();
    }

    @Operation(summary = "Change a recovery setting", description = "Needs platform.reliability.manage; If-Match = the setting's version.")
    @PutMapping(path = "/settings/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<SettingView> setting(@PathVariable @Pattern(regexp = "^[a-z][a-z0-9_]{2,39}$") String code, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody SettingJson body) {
        return service.updateSetting(code, Versions.fromIfMatch(ifMatch), new SettingRequest(body.intValue(), body.textValue()));
    }

    @Operation(summary = "Record where a backup was copied", description = "Needs platform.reliability.manage. One copy per backup and region; recording again replaces it.")
    @PostMapping(path = "/copies", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    CopyView copy(@Valid @RequestBody CopyJson body) {
        return service.recordCopy(new CopyRequest(body.id(), body.backupRunId(), body.region(), body.encrypted(), body.keyRef(), body.immutableUntil(), body.deletionProtected(), body.separateCredentials(), body.verifiedAt()));
    }

    @Operation(summary = "Record a timed restore drill", description = "Needs platform.reliability.manage. The id makes a retry safe; the tier's RTO is kept with the drill.")
    @PostMapping(path = "/drills", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DrillView drill(@Valid @RequestBody DrillJson body) {
        return service.recordDrill(new DrillRequest(body.id(), body.backupRunId(), body.startedAt(), body.finishedAt(), body.passed(), body.note()));
    }

    @Operation(summary = "Record the database's recovery window", description = "Needs platform.reliability.manage. Reported by the operator's monitor.")
    @PutMapping(path = "/pitr", consumes = MediaType.APPLICATION_JSON_VALUE)
    PitrView pitr(@Valid @RequestBody PitrJson body) {
        return service.recordPitr(new PitrRequest(body.earliestRestorePoint(), body.archiveLagMinutes()));
    }

    @Operation(summary = "Record performance measurements (CI or by hand)", description = "Needs platform.reliability.manage. Each item has its own id; a replay is ignored.")
    @PostMapping(path = "/measurements", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Saved measurements(@Valid @RequestBody MeasurementsJson body) {
        return new Saved(service.recordMeasurements(new MeasurementsRequest(body.source(), body.buildRef(), body.items() == null ? null : body.items().stream().map(i -> new ReliabilityService.MeasurementItem(i.id(), i.code(), i.valueMs(), i.measuredAt())).toList())));
    }
}
