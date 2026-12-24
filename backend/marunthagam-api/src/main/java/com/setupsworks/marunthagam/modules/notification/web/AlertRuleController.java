package com.setupsworks.marunthagam.modules.notification.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.notification.service.AlertRuleService;
import com.setupsworks.marunthagam.modules.notification.service.AlertRuleService.AlertRule;
import com.setupsworks.marunthagam.modules.notification.service.AlertRuleService.AlertRules;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Alert rules (NTF-05, {@code notification.rule.view} / {@code .manage}). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/alert-rules", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Alert rules", description = "Which alerts a business wants (low stock, near expiry, credit overdue, "
        + "licence expiry, device not synced) and how early.")
class AlertRuleController {

    record AlertRuleRequest(@NotNull(message = "Choose on or off.") Boolean enabled, Integer threshold) {
    }

    private final AlertRuleService service;

    AlertRuleController(AlertRuleService service) {
        this.service = service;
    }

    @Operation(summary = "The alert rules", description = "All five rules with the business's choice (or the default) "
            + "and each rule's own version, 0 until first saved.")
    @ApiResponse(responseCode = "200", description = "The rules")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    AlertRules listAlertRules() {
        return service.list();
    }

    @Operation(summary = "Change an alert rule", description = "If-Match: the rule's version (0 if never saved). "
            + "A rule with a number needs it inside its range; a rule without one must not send it. Saving the same "
            + "values again keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), "
            + "NOTIFICATION_RULE_THRESHOLD_REQUIRED, NOTIFICATION_RULE_THRESHOLD_NOT_ALLOWED, "
            + "NOTIFICATION_RULE_THRESHOLD_RANGE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "NOTIFICATION_RULE_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AlertRule> updateAlertRule(@PathVariable String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody AlertRuleRequest r) {
        AlertRule saved = service.update(code, Versions.fromIfMatch(ifMatch), r.enabled(), r.threshold());
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }
}
