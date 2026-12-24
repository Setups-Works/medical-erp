package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.CustomerInterestService;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerInterestService.InterestReport;
import com.setupsworks.marunthagam.modules.reporting.service.PartyNetPositionService;
import com.setupsworks.marunthagam.modules.reporting.service.PartyNetPositionService.NetPosition;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Interest on a customer's overdue invoices (PTY-29) and the net of a customer-and-supplier (PTY-25). Permissions in the services. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party interest and net position", description = "Interest on overdue and the netted position of a customer who is also a supplier.")
class PartyInterestReportController {

    private final CustomerInterestService interest;
    private final PartyNetPositionService net;

    PartyInterestReportController(CustomerInterestService interest, PartyNetPositionService net) {
        this.interest = interest;
        this.net = net;
    }

    @Operation(operationId = "getCustomerInterest", summary = "Interest on a customer's overdue invoices",
            description = "Needs the interest setting on and a rate on the customer. Before GST; nothing is posted.")
    @ApiResponse(responseCode = "200", description = "One line per overdue invoice and the total")
    @ApiResponse(responseCode = "422", description = "REPORTING_INTEREST_OFF, REPORTING_INTEREST_NOT_SET")
    @GetMapping("/customers/{customerId}/interest")
    InterestReport customerInterest(@PathVariable UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return interest.report(customerId, asOf);
    }

    @Operation(operationId = "getPartyNetPosition", summary = "What a customer who is also a supplier owes and is owed, netted",
            description = "Either record of the pair. Shown, never posted.")
    @ApiResponse(responseCode = "200", description = "Receivable, payable and the net")
    @ApiResponse(responseCode = "404", description = "REPORTING_ROLE_LINK_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "REPORTING_NET_OFF")
    @GetMapping("/parties/{id}/net-position")
    NetPosition netPosition(@PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return net.of(id, asOf);
    }
}
