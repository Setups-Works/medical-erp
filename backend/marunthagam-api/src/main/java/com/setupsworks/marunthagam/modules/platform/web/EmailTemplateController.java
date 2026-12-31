package com.setupsworks.marunthagam.modules.platform.web;

import java.util.List;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Draft;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Layout;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Rendered;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Template;
import com.setupsworks.marunthagam.modules.platform.service.EmailTemplateAdminService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The wording of every email, Marunthagam staff only: platform.email.manage, checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/email-templates", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform email templates", description = "Marunthagam staff change the wording of the emails the system sends.")
class EmailTemplateController {

    @Schema(name = "EmailTemplateDraft")
    record DraftRequest(
            @NotBlank(message = "Enter a subject.") @Size(min = 3, max = 200, message = "Use 3 to 200 characters.") String subject,
            @NotBlank(message = "Enter a heading.") @Size(min = 2, max = 150, message = "Use 2 to 150 characters.") String heading,
            @NotBlank(message = "Enter the message.") @Size(min = 10, max = 5000, message = "Use 10 to 5000 characters.") String body,
            @Size(max = 40, message = "Use 2 to 40 characters.") String buttonLabel) {

        Draft draft() {
            return new Draft(subject, heading, body, buttonLabel);
        }
    }

    @Schema(name = "EmailTemplateTest")
    record TestRequest(
            @NotBlank(message = "Enter an email address.") @Email(message = "Enter a valid email address.")
            @Size(max = 254, message = "Enter a valid email address.") String to,
            @NotNull @Valid DraftRequest draft) {
    }

    @Schema(name = "EmailLayoutRequest")
    record LayoutRequest(
            @NotBlank(message = "Enter the footer.") @Size(min = 3, max = 500, message = "Use 3 to 500 characters.") String footerText,
            @Email(message = "Enter a valid email address.") @Size(max = 254, message = "Enter a valid email address.") String supportEmail) {
    }

    /** {@code sendingEnabled} false: no mail server is set up, so a test can't be sent. */
    @Schema(name = "EmailTemplateList")
    record TemplateList(List<Template> items, Layout layout, boolean sendingEnabled) {
    }

    private final EmailTemplateAdminService service;

    EmailTemplateController(EmailTemplateAdminService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Every email with its current wording", description = "Marunthagam staff, platform.email.manage.")
    @ApiResponse(responseCode = "200", description = "The emails in menu order, and the footer they share")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    TemplateList listEmailTemplates() {
        return new TemplateList(service.list(), service.layout(), service.sendingEnabled());
    }

    @PutMapping(path = "/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Change the wording of an email", description = "If-Match: the email's version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, EMAIL_TEMPLATE_INVALID, EMAIL_TEMPLATE_VARIABLE_UNKNOWN, EMAIL_TEMPLATE_VARIABLE_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "EMAIL_TEMPLATE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    ResponseEntity<Template> updateEmailTemplate(@PathVariable String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody DraftRequest r) {
        return versioned(service.save(code, Versions.fromIfMatch(ifMatch), r.draft()));
    }

    @PostMapping("/{code}/reset")
    @Operation(summary = "Use the original wording again", description = "If-Match: the email's version.")
    @ApiResponse(responseCode = "200", description = "The original wording; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "EMAIL_TEMPLATE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    ResponseEntity<Template> resetEmailTemplate(@PathVariable String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return versioned(service.reset(code, Versions.fromIfMatch(ifMatch)));
    }

    @PostMapping(path = "/{code}/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "The finished email for a draft, with sample values", description = "Saves and sends nothing.")
    @ApiResponse(responseCode = "200", description = "Subject, HTML page and plain text")
    @ApiResponse(responseCode = "400", description = "As when saving")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "EMAIL_TEMPLATE_NOT_FOUND")
    Rendered previewEmailTemplate(@PathVariable String code, @Valid @RequestBody DraftRequest r) {
        return service.preview(code, r.draft());
    }

    @PostMapping(path = "/{code}/test", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Send a draft to one address, with sample values")
    @ApiResponse(responseCode = "204", description = "The mail server took it")
    @ApiResponse(responseCode = "400", description = "As when saving")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "EMAIL_TEMPLATE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "EMAIL_NOT_CONFIGURED")
    @ApiResponse(responseCode = "502", description = "EMAIL_SEND_FAILED")
    void testEmailTemplate(@PathVariable String code, @Valid @RequestBody TestRequest r) {
        service.sendTest(code, r.draft().draft(), r.to());
    }

    @PutMapping(path = "/layout", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Change the lines under every email", description = "If-Match: the layout's version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, EMAIL_TEMPLATE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    ResponseEntity<Layout> updateEmailLayout(@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody LayoutRequest r) {
        Layout saved = service.saveLayout(Versions.fromIfMatch(ifMatch), r.footerText(), r.supportEmail());
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    private static ResponseEntity<Template> versioned(Template t) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }
}
