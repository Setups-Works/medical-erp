package com.setupsworks.marunthagam.modules.assistant.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.assistant.service.AssistantSettingsService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AIA-08 / AIA-10 (/admin/assistant): the notice, the switch, the limits and what was used. */
@RestController
@RequestMapping(path = "/api/v1/admin/assistant/settings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Assistant")
class AssistantSettingsController {

    private final AssistantSettingsService service;

    AssistantSettingsController(AssistantSettingsService service) {
        this.service = service;
    }

    @Operation(operationId = "getAssistantSettings", summary = "Settings, notice and usage", description = "Needs assistant.settings.manage.")
    @GetMapping
    AssistantSettingsService.View read() {
        return service.read();
    }

    @Operation(operationId = "saveAssistantSettings", summary = "Accept the notice, switch on or off, set limits", description = "Needs assistant.settings.manage; If-Match = version once saved.")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    AssistantSettingsService.View save(@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody AssistantSettingsService.Change body) {
        return service.save(ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), body);
    }
}
