package com.setupsworks.marunthagam.modules.notification.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.notification.service.SmsIntegrationService;
import com.setupsworks.marunthagam.modules.notification.service.SmsIntegrationService.Overview;
import com.setupsworks.marunthagam.modules.notification.service.SmsIntegrationService.SettingView;
import com.setupsworks.marunthagam.modules.notification.service.SmsIntegrationService.TemplateView;
import com.setupsworks.marunthagam.modules.notification.service.SmsIntegrationService.TestResult;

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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** SMS integration (NTF-04). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/sms", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "SMS integration", description = "The business's DLT sender header and entity id, its registered templates, a test send and recent results.")
class SmsIntegrationController {

    @Schema(name = "SmsSettingRequest")
    record SettingRequest(Boolean enabled, String senderId, String entityId) {
    }

    @Schema(name = "SmsTemplateRequest")
    record TemplateRequest(String purpose, String name, String dltTemplateId, String category, String body, Boolean active) {
    }

    @Schema(name = "SmsTestRequest")
    record TestRequest(UUID templateId, String to) {
    }

    private final SmsIntegrationService service;

    SmsIntegrationController(SmsIntegrationService service) {
        this.service = service;
    }

    @Operation(operationId = "getSmsIntegration", summary = "SMS status: transport, settings, templates and recent results", description = "Needs notification.sms.view.")
    @GetMapping
    Overview overview() {
        return service.overview();
    }

    @Operation(operationId = "saveSmsSettings", summary = "Save the DLT sender header and entity id and switch SMS on or off", description = "Needs notification.sms.manage. If-Match = the settings' version (0 until first saved).")
    @PutMapping(path = "/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SettingView> saveSettings(@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody SettingRequest r) {
        SettingView v = service.saveSetting(Versions.fromIfMatch(ifMatch), Boolean.TRUE.equals(r.enabled()), r.senderId(), r.entityId());
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(operationId = "registerSmsTemplate", summary = "Register a DLT-approved template", description = "Needs notification.sms.manage. One live template per purpose; 409 SMS_TEMPLATE_DUPLICATE.")
    @PostMapping(path = "/templates", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TemplateView> createTemplate(@RequestBody TemplateRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.saveTemplate(null, null, r.purpose(), r.name(), r.dltTemplateId(), r.category(), r.body(), !Boolean.FALSE.equals(r.active())));
    }

    @Operation(operationId = "changeSmsTemplate", summary = "Change a template or switch it on or off", description = "Needs notification.sms.manage. If-Match = the template's version.")
    @PutMapping(path = "/templates/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    TemplateView changeTemplate(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody TemplateRequest r) {
        return service.saveTemplate(id, Versions.fromIfMatch(ifMatch), r.purpose(), r.name(), r.dltTemplateId(), r.category(), r.body(), !Boolean.FALSE.equals(r.active()));
    }

    @Operation(operationId = "sendSmsTest", summary = "Send a registered template to a mobile with sample values", description = "Needs notification.sms.manage. 409 SMS_NO_TRANSPORT while Marunthagam has no provider; 429 SMS_TEST_TOO_SOON.")
    @PostMapping(path = "/test", consumes = MediaType.APPLICATION_JSON_VALUE)
    TestResult test(@RequestBody TestRequest r) {
        return service.sendTest(r.templateId(), r.to());
    }
}
