package com.setupsworks.marunthagam.modules.purchase.web;

import java.io.IOException;

import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxReceivedResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxIntake;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Where the mail provider delivers supplier bills (PUR-21). Public: nobody is signed in, so no permission is named; the
 * shared secret proves it is the provider, and {@link PurchaseInboxIntake} checks it before anything else.
 */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase inbox", description = "Distributor bills received by email, drafts to review.")
class PurchaseInboxMailController {

    private final PurchaseInboxIntake intake;

    PurchaseInboxMailController(PurchaseInboxIntake intake) {
        this.intake = intake;
    }

    @Operation(summary = "The mail provider posts a received email here",
            description = "multipart: email = the raw MIME message; recipient (optional). Header "
                    + "X-Meno-Inbound-Secret. 404 for a wrong secret or an unknown address, so neither can be probed.")
    @SecurityRequirements
    @ApiResponse(responseCode = "202", description = "Kept")
    @PostMapping(path = "/public/purchase-inbox/mail", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    InboxReceivedResponse receivePurchaseMail(
            @RequestHeader(value = "X-Meno-Inbound-Secret", required = false) String secret,
            @RequestParam(required = false) String recipient, @RequestPart("email") MultipartFile email)
            throws IOException {
        return new InboxReceivedResponse(intake.receive(secret, recipient, email.getBytes()));
    }
}
