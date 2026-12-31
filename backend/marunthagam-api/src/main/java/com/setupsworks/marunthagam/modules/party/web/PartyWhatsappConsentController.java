package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.dto.request.WhatsappConsentRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PaymentReminderResponse;
import com.setupsworks.marunthagam.modules.party.service.PaymentReminderService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A customer's consent to WhatsApp messages. Whoever adds or corrects a customer, at the counter too, may record what the
 * customer said. Permissions checked here; tenant from the token.
 */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}/whatsapp-consent", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Payment reminders", description = "When to remind about a party's bills.")
class PartyWhatsappConsentController {

    private final PaymentReminderService service;

    PartyWhatsappConsentController(PaymentReminderService service) {
        this.service = service;
    }

    @Operation(operationId = "setPartyWhatsappConsent", summary = "Record a customer's WhatsApp consent", description = "Needs party.reminder.manage or party.customer.create. Read it from the party's reminders.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "PARTY_REMINDER_PHONE_REQUIRED, PARTY_REMINDER_SMS_CUSTOMER_ONLY")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission({ "party.reminder.manage", "party.customer.create" })
    PaymentReminderResponse setPartyWhatsappConsent(@PathVariable UUID id, @Valid @RequestBody WhatsappConsentRequest r) {
        return service.setWhatsappConsent(id, r.agreed());
    }
}
