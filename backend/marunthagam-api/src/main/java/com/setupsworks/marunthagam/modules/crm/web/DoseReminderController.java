package com.setupsworks.marunthagam.modules.crm.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.crm.service.DoseReminderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/** NTF-06 (/crm/reminders?type=dose): dose reminders set up with the patient's consent. */
@RestController
@RequestMapping(path = "/api/v1/crm/dose-reminders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Dose reminders")
class DoseReminderController {

    @Schema(name = "DoseSettingsRequest")
    record SettingsJson(boolean enabled, @Size(max = 80) String template, boolean nameMedicine) {
    }

    private final DoseReminderService service;

    DoseReminderController(DoseReminderService service) {
        this.service = service;
    }

    @Operation(operationId = "listDosePlans", summary = "Dose reminders", description = "Needs crm.dose.view.")
    @GetMapping
    DoseReminderService.Page list(@RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(q, page, size);
    }

    @Operation(operationId = "getDoseSettings", summary = "Whether dose reminders are sent", description = "Needs crm.dose.view.")
    @GetMapping("/settings")
    DoseReminderService.Settings settings() {
        return service.settings();
    }

    @Operation(operationId = "saveDoseSettings", summary = "Switch dose reminders on or off", description = "Needs crm.dose.manage.")
    @PutMapping(path = "/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    DoseReminderService.Settings save(@Valid @RequestBody SettingsJson body) {
        return service.save(body.enabled(), body.template(), body.nameMedicine());
    }

    @Operation(operationId = "suggestDoseMedicines", summary = "Medicines on this customer's recent bills", description = "Needs crm.dose.manage.")
    @GetMapping("/suggestions")
    List<String> suggestions(@RequestParam UUID partyId) {
        return service.suggestions(partyId);
    }

    @Operation(operationId = "createDosePlan", summary = "Set up a reminder with the patient's consent", description = "Needs crm.dose.manage. The id makes a retry safe.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DoseReminderService.Plan create(@RequestBody DoseReminderService.Create body) {
        return service.create(body);
    }

    @Operation(operationId = "changeDosePlan", summary = "Change, pause or resume a reminder", description = "Needs crm.dose.manage; If-Match = version.")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    DoseReminderService.Plan change(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody DoseReminderService.Change body) {
        return service.change(id, Versions.fromIfMatch(ifMatch), body);
    }

    @Operation(operationId = "withdrawDoseConsent", summary = "The patient says stop", description = "Needs crm.dose.manage. Stops the reminders and erases the medicine name.")
    @PostMapping("/{id}/withdraw")
    DoseReminderService.Plan withdraw(@PathVariable UUID id) {
        return service.withdraw(id);
    }

    @Operation(operationId = "listDoseMessages", summary = "What was sent for a reminder", description = "Needs crm.dose.view.")
    @GetMapping("/{id}/messages")
    List<DoseReminderService.Message> messages(@PathVariable UUID id) {
        return service.messages(id);
    }
}
