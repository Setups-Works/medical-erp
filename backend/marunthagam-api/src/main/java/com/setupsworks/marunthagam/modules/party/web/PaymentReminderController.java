package com.setupsworks.marunthagam.modules.party.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.PaymentReminderService;
import com.setupsworks.marunthagam.modules.party.service.PaymentReminderService.ReminderView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Payment reminders of one supplier or customer (PTY-21). Permissions in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}/reminders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Payment reminders", description = "When to remind about a party's bills.")
class PaymentReminderController {

    @Schema(name = "PartyReminderRequest")
    record PartyReminderRequest(@NotNull @Size(min = 1, max = 5) List<@NotNull @Min(0) @Max(60) Integer> daysBefore,
            boolean viaInApp, boolean viaSms, boolean viaEmail, boolean viaWhatsapp, boolean whatsappOptIn,
            @Min(1) @Max(90) Integer overdueEveryDays) {
    }

    private final PaymentReminderService service;

    PaymentReminderController(PaymentReminderService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyReminders", summary = "Payment reminders", description = "ETag = the rule's version (0 while none).")
    @ApiResponse(responseCode = "200", description = "The rule, or none")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND")
    @GetMapping
    ResponseEntity<ReminderView> getPartyReminders(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(operationId = "setPartyReminders", summary = "Set the payment reminders", description = "Changing an existing rule needs If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_MERGED")
    @ApiResponse(responseCode = "422", description = "PARTY_REMINDERS_OFF, PARTY_REMINDER_*")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ReminderView> setPartyReminders(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyReminderRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        return tagged(service.set(id, new PaymentReminderService.RuleInput(r.daysBefore(), r.viaInApp(), r.viaSms(),
                r.viaEmail(), r.viaWhatsapp(), r.whatsappOptIn(), r.overdueEveryDays()), version));
    }

    @Operation(operationId = "clearPartyReminders", summary = "Remove the payment reminders", description = "If-Match: the rule's version.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_MERGED")
    @DeleteMapping
    ResponseEntity<Void> clearPartyReminders(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.clear(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<ReminderView> tagged(ReminderView v) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }
}
