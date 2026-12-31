package com.setupsworks.marunthagam.modules.notification.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.CapRequest;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.CapState;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.LibraryAddRequest;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.LibraryView;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.MessagePage;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.RateRequest;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.RateView;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.Summary;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.TemplateRequest;
import com.setupsworks.marunthagam.modules.notification.service.WhatsAppUsageService.TemplateView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** WhatsApp usage and cost (/admin/integrations/whatsapp/usage, NTF-08). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/whatsapp-usage", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "WhatsApp usage", description = "Messages by Meta category, template approval status, cost per branch and month, and the monthly cap with its alert.")
class WhatsAppUsageController {

    private final WhatsAppUsageService service;

    WhatsAppUsageController(WhatsAppUsageService service) {
        this.service = service;
    }

    @Operation(operationId = "getWhatsAppUsage", summary = "A month's messages and cost by category, branch and template, with the cap", description = "Needs notification.whatsapp.view. month = YYYY-MM (this month by default, India time). Cost is at the per-message rates the business entered; money is a decimal string.")
    @GetMapping
    Summary summary(@RequestParam(required = false) String month) {
        return service.summary(month);
    }

    @Operation(operationId = "listWhatsAppMessages", summary = "The month's messages, newest first (numbers are masked)", description = "Needs notification.whatsapp.view. Status SENT, FAILED or BLOCKED (cap reached).")
    @GetMapping("/messages")
    MessagePage messages(@RequestParam(required = false) String month, @RequestParam(required = false) String status, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.messages(month, status, page, size);
    }

    @Operation(operationId = "listWhatsAppTemplates", summary = "The business's templates and their approval status", description = "Needs notification.whatsapp.view.")
    @GetMapping("/templates")
    List<TemplateView> templates() {
        return service.templates();
    }

    @Operation(operationId = "createWhatsAppTemplate", summary = "Add a template to the list", description = "Needs notification.whatsapp.manage. The id is made by the client. Repeating it returns the same template.")
    @PostMapping(path = "/templates", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    TemplateView createTemplate(@RequestBody TemplateRequest request) {
        return service.createTemplate(request);
    }

    @Operation(operationId = "updateWhatsAppTemplate", summary = "Change a template's category, status or refusal reason", description = "Needs notification.whatsapp.manage. If-Match = version.")
    @PutMapping(path = "/templates/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    TemplateView updateTemplate(@PathVariable UUID id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody TemplateRequest request) {
        return service.updateTemplate(id, Versions.fromIfMatch(ifMatch), request);
    }

    @Operation(operationId = "deleteWhatsAppTemplate", summary = "Remove a template from the list")
    @DeleteMapping("/templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTemplate(@PathVariable UUID id) {
        service.deleteTemplate(id);
    }

    @Operation(operationId = "listWhatsAppLibrary", summary = "Ready-made wording for every message the business can send", description = "Needs notification.whatsapp.view. added = the business's list has this name with a message text.")
    @GetMapping("/library")
    List<LibraryView> library() {
        return service.library();
    }

    @Operation(operationId = "addWhatsAppLibraryTemplates", summary = "Copy library wording into the business's templates", description = "Needs notification.whatsapp.manage. No code = every message not there yet. Adding again changes nothing.")
    @PostMapping(path = "/library", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<LibraryView> addFromLibrary(@RequestBody LibraryAddRequest request) {
        return service.addFromLibrary(request);
    }

    @Operation(operationId = "listWhatsAppRates", summary = "Per-message rates by category and the date they start", description = "Needs notification.whatsapp.view.")
    @GetMapping("/rates")
    List<RateView> rates() {
        return service.rates();
    }

    @Operation(operationId = "setWhatsAppRate", summary = "Set a category's per-message rate from a date", description = "Needs notification.whatsapp.manage. A message costs the rate in force on the day it is sent.")
    @PutMapping(path = "/rates", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<RateView> putRate(@RequestBody RateRequest request) {
        return service.putRate(request);
    }

    @Operation(operationId = "setWhatsAppCap", summary = "Set the monthly cap and the alert percent", description = "Needs notification.whatsapp.manage. 0 = no cap on that measure. First save: no If-Match; later: If-Match = version.")
    @PutMapping(path = "/cap", consumes = MediaType.APPLICATION_JSON_VALUE)
    CapState putCap(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody CapRequest request) {
        return service.putCap(ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), request);
    }
}
