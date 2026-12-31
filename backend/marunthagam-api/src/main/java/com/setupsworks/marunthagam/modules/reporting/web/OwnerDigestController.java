package com.setupsworks.marunthagam.modules.reporting.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.reporting.service.OwnerDigestService;
import com.setupsworks.marunthagam.modules.reporting.service.OwnerDigestService.Preview;
import com.setupsworks.marunthagam.modules.reporting.service.OwnerDigestService.RunPage;
import com.setupsworks.marunthagam.modules.reporting.service.OwnerDigestService.SaveRequest;
import com.setupsworks.marunthagam.modules.reporting.service.OwnerDigestService.SendResult;
import com.setupsworks.marunthagam.modules.reporting.service.OwnerDigestService.Settings;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Owner daily digest (/admin/notifications/digest, NTF-07). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/owner-digest", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Owner digest", description = "The end-of-day summary sent to the owner by email and WhatsApp.")
class OwnerDigestController {

    private final OwnerDigestService service;

    OwnerDigestController(OwnerDigestService service) {
        this.service = service;
    }

    @Operation(operationId = "getOwnerDigestSettings", summary = "The digest settings (defaults when none are saved) and what can be chosen", description = "Needs reporting.digest.view.")
    @GetMapping
    Settings settings() {
        return service.settings();
    }

    @Operation(operationId = "saveOwnerDigestSettings", summary = "Set up or change the digest", description = "Needs reporting.digest.manage. First save: no If-Match; later: If-Match = version. A scheduled send runs as the person who saved.")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    Settings save(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody SaveRequest request) {
        return service.save(ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), request);
    }

    @Operation(operationId = "previewOwnerDigest", summary = "Today's digest as it would be sent", description = "Needs reporting.digest.view. Sections the person may not see say so.")
    @GetMapping("/preview")
    Preview preview() {
        return service.preview();
    }

    @Operation(operationId = "sendOwnerDigestNow", summary = "Send today's digest now to the saved recipients", description = "Needs reporting.digest.manage and saved settings. Each send is logged.")
    @PostMapping("/send")
    SendResult send() {
        return service.sendNow();
    }

    @Operation(operationId = "listOwnerDigestRuns", summary = "The send log, newest first", description = "Needs reporting.digest.view. Addresses and numbers are masked.")
    @GetMapping("/runs")
    RunPage runs(@RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.runs(page, size);
    }
}
