package com.setupsworks.marunthagam.modules.tenancy.web;

import com.setupsworks.marunthagam.modules.tenancy.service.EditionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the signed-in person's business sells as (PLT-02), for the menus and the top bar. No permission needed. */
@RestController
@RequestMapping(path = "/api/v1/me/edition", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Firms")
class MyEditionController {

    private final EditionService service;

    MyEditionController(EditionService service) {
        this.service = service;
    }

    @Operation(operationId = "getMyEdition", summary = "Whether my business is retail, wholesale or both",
            description = "From the business's active firms; before the first firm exists, from its business type.")
    @ApiResponse(responseCode = "200", description = "RETAIL, WHOLESALE or BOTH, with its label, and the business's name")
    @GetMapping
    EditionService.MyEdition get() {
        return service.mine();
    }
}
