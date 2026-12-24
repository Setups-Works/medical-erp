package com.setupsworks.marunthagam.modules.notification.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.notification.service.EmailSettingService;
import com.setupsworks.marunthagam.modules.notification.service.EmailSettingService.EmailSettings;
import com.setupsworks.marunthagam.modules.notification.service.EmailSettingService.TestResult;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Email notification settings (NTF-02, {@code notification.email.view} / {@code .manage}). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/email-settings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Email notifications", description = "Whether the business emails, the sender name and reply-to address, "
        + "and which kinds of email (invoices, reports, alerts) are allowed.")
class EmailSettingController {

    record EmailSettingRequest(@NotNull(message = "Choose on or off.") Boolean enabled,
            @Size(max = 60, message = "Use at most 60 characters.") String senderName,
            @Size(max = 254, message = "Use at most 254 characters.") String replyTo,
            @NotNull(message = "Choose on or off.") Boolean invoices,
            @NotNull(message = "Choose on or off.") Boolean reports,
            @NotNull(message = "Choose on or off.") Boolean alerts) {
    }

    record EmailTestRequest(@NotNull(message = "Enter an email address.")
            @Size(max = 254, message = "Use at most 254 characters.") String to) {
    }

    private final EmailSettingService service;

    EmailSettingController(EmailSettingService service) {
        this.service = service;
    }

    @Operation(summary = "The email settings", description = "Email is off until the business first saves. "
            + "version is 0 until then. serverConfigured is false when Marunthagam has no mail server.")
    @ApiResponse(responseCode = "200", description = "The settings; ETag = the version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ResponseEntity<EmailSettings> getEmailSettings() {
        EmailSettings s = service.get();
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Change the email settings", description = "If-Match: the version (0 if never saved). "
            + "Blank sender name or reply-to means none. Saving the same values again keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, NOTIFICATION_EMAIL_SENDER_NAME_INVALID, "
            + "NOTIFICATION_EMAIL_ADDRESS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<EmailSettings> updateEmailSettings(
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody EmailSettingRequest r) {
        EmailSettings saved = service.update(Versions.fromIfMatch(ifMatch), r.enabled(), r.senderName(),
                r.replyTo(), r.invoices(), r.reports(), r.alerts());
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    @Operation(summary = "Send a test email", description = "Sends one short test message to the address. Without a "
            + "mail server on Marunthagam it is only logged and serverConfigured is false. One per business per 30 seconds.")
    @ApiResponse(responseCode = "200", description = "Handed to the mail server (or logged)")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, NOTIFICATION_EMAIL_ADDRESS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "429", description = "NOTIFICATION_EMAIL_TEST_TOO_SOON")
    @PostMapping(path = "/test", consumes = MediaType.APPLICATION_JSON_VALUE)
    TestResult sendTestEmail(@Valid @RequestBody EmailTestRequest r) {
        return service.sendTest(r.to());
    }
}
