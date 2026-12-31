package com.setupsworks.marunthagam.modules.reporting.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.AlertPage;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.Detail;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.NoteRequest;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.RuleRequest;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.RuleView;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.RunResult;
import com.setupsworks.marunthagam.modules.reporting.service.FraudDetectionService.StatusRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Insider-fraud detection (/reports/fraud-alerts, SEC-05). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/fraud-alerts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Fraud alerts", description = "Rules that spot unusual activity by one person, the alerts they raise and the cases worked on them.")
class FraudAlertController {

    private final FraudDetectionService service;

    FraudAlertController(FraudDetectionService service) {
        this.service = service;
    }

    @Operation(operationId = "listFraudAlerts", summary = "Alerts, newest first", description = "Needs reporting.fraud.view. Status OPEN, REVIEWING, DISMISSED or CONFIRMED; rule = a rule code. openCount = alerts still being worked.")
    @GetMapping
    AlertPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String rule, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(status, rule, page, size);
    }

    @Operation(operationId = "getFraudAlert", summary = "One alert with its case notes", description = "Needs reporting.fraud.view.")
    @GetMapping("/{id}")
    Detail get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "addFraudCaseNote", summary = "Add a note to a case", description = "Needs reporting.fraud.manage. Notes are never changed or removed.")
    @PostMapping(path = "/{id}/notes", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail addNote(@PathVariable UUID id, @RequestBody NoteRequest request) {
        return service.addNote(id, request);
    }

    @Operation(operationId = "setFraudCaseStatus", summary = "Move a case: reviewing, dismissed or confirmed", description = "Needs reporting.fraud.manage. A note is required; dismissed and confirmed are final. If-Match = version.")
    @PostMapping(path = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail setStatus(@PathVariable UUID id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody StatusRequest request) {
        return service.setStatus(id, Versions.fromIfMatch(ifMatch), request);
    }

    @Operation(operationId = "listFraudRules", summary = "The rules with this business's thresholds", description = "Needs reporting.fraud.view. A rule not changed shows its starting threshold (saved = false).")
    @GetMapping("/rules")
    List<RuleView> rules() {
        return service.rules();
    }

    @Operation(operationId = "saveFraudRule", summary = "Switch a rule on or off and set its threshold, window and hours", description = "Needs reporting.fraud.manage. First save of a rule: no If-Match; later: If-Match = version.")
    @PutMapping(path = "/rules/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    RuleView saveRule(@PathVariable String code, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody RuleRequest request) {
        return service.saveRule(code, ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), request);
    }

    @Operation(operationId = "runFraudCheck", summary = "Check today's activity now", description = "Needs reporting.fraud.manage. Raises an alert for each rule and person at or over the threshold that has none yet for today.")
    @PostMapping("/run")
    RunResult run() {
        return service.runNow();
    }
}
