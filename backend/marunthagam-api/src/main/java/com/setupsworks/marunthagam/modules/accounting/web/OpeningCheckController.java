package com.setupsworks.marunthagam.modules.accounting.web;

import com.setupsworks.marunthagam.modules.accounting.dto.response.OpeningCheckResponse;
import com.setupsworks.marunthagam.modules.accounting.service.OpeningCheckService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Opening Dr = Cr check ({@code accounting.opening.view}). */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Opening balances", description = "Do the opening balances of parties and ledger accounts debit as much as they credit?")
@RequiresPermission("accounting.opening.view")
class OpeningCheckController {

    private final OpeningCheckService service;

    OpeningCheckController(OpeningCheckService service) {
        this.service = service;
    }

    @Operation(operationId = "getOpeningBalanceCheck", summary = "Total opening debits and credits, and their difference",
            description = "Adds the opening balances of suppliers, customers and retailers to the imported ledger "
                    + "accounts. balanced is true when debit equals credit. Money is a decimal string with 4 places. "
                    + "The difference is shown, never forced. Stock value is not included: enter it as a ledger line.")
    @GetMapping("/opening-balance-check")
    OpeningCheckResponse check() {
        return service.check();
    }
}
