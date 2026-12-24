package com.setupsworks.marunthagam.modules.developer.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.MessagePage;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.MessageStatus;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.MessageView;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.WebhookInput;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.WebhookList;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.WebhookSecret;
import com.setupsworks.marunthagam.modules.developer.service.WebhookService.WebhookView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Webhooks of a business (ADM-12). */
@RestController
@RequestMapping(path = "/api/v1/webhooks", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Webhooks", description = "Messages Marunthagam sends to another program when something happens.")
class WebhookController {

    /** {@code enabled} left out means on. */
    @Schema(name = "WebhookRequest")
    record WebhookRequest(
            @NotBlank(message = "Give the webhook a name.") @Size(max = 80, message = "Use up to 80 characters.") @Pattern(regexp = "^[^\\p{Cntrl}]*$", message = "Remove special characters.") String name,
            @NotBlank(message = "Enter the address that receives the messages.") @Size(max = 500, message = "Use up to 500 characters.") String url,
            @NotEmpty(message = "Choose at least one thing to send.") @Size(max = 50) List<@NotNull @Size(max = 40) String> events,
            Boolean enabled) {

        WebhookInput toInput() {
            return new WebhookInput(name, url, events, enabled == null || enabled);
        }
    }

    private final WebhookService service;

    WebhookController(WebhookService service) {
        this.service = service;
    }

    @Operation(operationId = "listWebhooks", summary = "Webhooks, and the things Marunthagam can send")
    @GetMapping
    WebhookList list() {
        return service.list();
    }

    @Operation(operationId = "createWebhook", summary = "Add a webhook", description = "The signing secret is in this answer only.")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "400", description = "DEVELOPER_WEBHOOK_URL_INVALID, DEVELOPER_EVENT_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "DEVELOPER_WEBHOOK_NAME_TAKEN, DEVELOPER_WEBHOOK_LIMIT")
    @ApiResponse(responseCode = "503", description = "SECURITY_VAULT_NOT_CONFIGURED")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    WebhookSecret create(@Valid @RequestBody WebhookRequest r) {
        return service.create(r.toInput());
    }

    @Operation(operationId = "updateWebhook", summary = "Change a webhook, or switch it off or on")
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, DEVELOPER_WEBHOOK_NAME_TAKEN")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    WebhookView update(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody WebhookRequest r) {
        return service.update(id, Versions.fromIfMatch(ifMatch), r.toInput());
    }

    @Operation(operationId = "renewWebhookSecret", summary = "Make a new signing secret; the old one stops at once")
    @PostMapping("/{id}/renew")
    WebhookSecret renew(@PathVariable UUID id) {
        return service.renew(id);
    }

    @Operation(operationId = "deleteWebhook", summary = "Remove a webhook and its messages")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @Operation(operationId = "testWebhook", summary = "Send a test message")
    @ApiResponse(responseCode = "200", description = "On its way")
    @ApiResponse(responseCode = "409", description = "DEVELOPER_WEBHOOK_OFF")
    @PostMapping("/{id}/test")
    MessageView test(@PathVariable UUID id) {
        return service.test(id);
    }

    @Operation(operationId = "listWebhookMessages", summary = "What was sent, newest first")
    @GetMapping("/{id}/messages")
    MessagePage messages(@PathVariable UUID id, @RequestParam(required = false) MessageStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.messages(id, status, page, size);
    }

    @Operation(operationId = "listAllWebhookMessages", summary = "What all webhooks sent, newest first")
    @GetMapping("/messages")
    MessagePage allMessages(@RequestParam(required = false) UUID webhookId,
            @RequestParam(required = false) @Size(max = 40) String event,
            @RequestParam(required = false) MessageStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.allMessages(webhookId, event, status, page, size);
    }

    @Operation(operationId = "resendWebhookMessage", summary = "Send a message once more")
    @ApiResponse(responseCode = "200", description = "On its way")
    @ApiResponse(responseCode = "404", description = "DEVELOPER_MESSAGE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "DEVELOPER_WEBHOOK_OFF")
    @PostMapping("/{id}/messages/{messageId}/again")
    MessageView again(@PathVariable UUID id, @PathVariable UUID messageId) {
        return service.again(id, messageId);
    }
}
