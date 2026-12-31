package com.setupsworks.marunthagam.modules.payment.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.dto.request.ChequeBounceRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBounceOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBounceResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerBouncesResponse;
import com.setupsworks.marunthagam.modules.payment.service.ChequeBounceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Cheque bounce (ACC-14). Permissions are checked here; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Cheque bounce", description = "Mark a customer's cheque as bounced: reverse the receipt, record the bank's reason and charge, flag the customer.")
class ChequeBounceController {

    private static final String VIEW = "payment.customer.view";
    private static final String MANAGE = "payment.customer.manage";

    private final ChequeBounceService service;

    ChequeBounceController(ChequeBounceService service) {
        this.service = service;
    }

    @Operation(operationId = "getChequeBounceOptions", summary = "Bounce reasons, whether the bank charge may be billed, and the flag limit",
            description = "Needs payment.customer.view or payment.customer.manage.")
    @ApiResponse(responseCode = "200", description = "Reasons, whether the charge may be billed, the flag limit")
    @GetMapping("/cheque-bounces/options")
    @RequiresPermission({VIEW, MANAGE})
    ChequeBounceOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listChequeBounces", summary = "Bounced cheques, newest first, of one customer or of everyone",
            description = "Needs payment.customer.view. With customerId: the count and whether the customer is flagged.")
    @ApiResponse(responseCode = "200", description = "Newest first, up to 200")
    @ApiResponse(responseCode = "404", description = "BOUNCE_CUSTOMER_NOT_FOUND (also another business's)")
    @GetMapping("/cheque-bounces")
    @RequiresPermission({VIEW, MANAGE})
    CustomerBouncesResponse list(@RequestParam(required = false) UUID customerId) {
        return service.list(customerId);
    }

    @Operation(operationId = "getChequeBounce", summary = "The bounce of one receipt", description = "Needs payment.customer.view.")
    @ApiResponse(responseCode = "200", description = "The bounce")
    @ApiResponse(responseCode = "404", description = "RECEIPT_NOT_FOUND (also another business's), BOUNCE_NOT_FOUND")
    @GetMapping("/customer-receipts/{id}/bounce")
    @RequiresPermission({VIEW, MANAGE})
    ChequeBounceResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "bounceCheque", summary = "Mark a cheque receipt as bounced",
            description = "Needs payment.customer.manage. If-Match = the receipt's version. Reverses the receipt (its invoices open again), records the bounce, bills the optional bank charge while the setting is on, flags the customer and tells the people who manage receipts.")
    @ApiResponse(responseCode = "201", description = "Recorded")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (BOUNCE_DATE_INVALID, BOUNCE_REASON_INVALID, BOUNCE_CHARGE_INVALID)")
    @ApiResponse(responseCode = "404", description = "RECEIPT_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, BOUNCE_ALREADY_RECORDED, RECEIPT_STATE_INVALID")
    @ApiResponse(responseCode = "422", description = "BOUNCE_NOT_A_CHEQUE, BOUNCE_CHARGE_OFF")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/customer-receipts/{id}/bounce", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<ChequeBounceResponse> bounce(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody ChequeBounceRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.bounce(id, Versions.fromIfMatch(ifMatch), r));
    }
}
