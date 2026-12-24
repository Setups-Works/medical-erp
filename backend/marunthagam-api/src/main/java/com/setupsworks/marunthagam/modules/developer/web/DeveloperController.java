package com.setupsworks.marunthagam.modules.developer.web;

import com.setupsworks.marunthagam.modules.developer.service.PublicApiService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the developer portal shows (INT-16). */
@RestController
@RequestMapping(path = "/api/v1/developer", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Developer portal", description = "The description of the calls an API key can make.")
class DeveloperController {

    private final PublicApiService service;

    DeveloperController(PublicApiService service) {
        this.service = service;
    }

    @Operation(operationId = "getPublicApi", summary = "OpenAPI description of the calls an API key can make")
    @ApiResponse(responseCode = "200", description = "An OpenAPI 3.1 document", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(type = "object")))
    @GetMapping("/openapi")
    String openApi() {
        return service.document();
    }
}
