package com.setupsworks.marunthagam.modules.crm.web;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.LoyaltyLedgerService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/loyalty-entries", produces = MediaType.APPLICATION_JSON_VALUE)
class LoyaltyLedgerController {

    private final LoyaltyLedgerService service;

    LoyaltyLedgerController(LoyaltyLedgerService service) {
        this.service = service;
    }

    @GetMapping
    LoyaltyLedgerService.Ledger listLoyaltyEntries(@RequestParam(required = false) UUID partyId) {
        return service.list(partyId);
    }

    @PostMapping
    LoyaltyLedgerService.Ledger addLoyaltyEntry(@Valid @RequestBody LoyaltyLedgerService.Create body) {
        return service.add(body);
    }
}
