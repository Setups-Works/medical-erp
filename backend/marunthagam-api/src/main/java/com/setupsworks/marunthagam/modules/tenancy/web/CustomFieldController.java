package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService.Change;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService.Create;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService.DefView;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService.HitView;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService.Options;
import com.setupsworks.marunthagam.modules.tenancy.service.CustomFieldService.ValuesView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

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

/** Custom fields on items, parties and documents (PLT-30, /admin/custom-fields). */
@RestController
@RequestMapping(path = "/api/v1/custom-fields", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Custom fields")
class CustomFieldController {

    record CreateJson(UUID id, @NotBlank @Size(max = 30) String target, @NotBlank @Size(max = 30) String key, @NotBlank @Size(max = 60) String label, @NotBlank @Size(max = 8) String type, @Size(max = 50) List<@Size(max = 60) String> options,
            boolean required, boolean searchable, boolean printable) {
    }

    record ChangeJson(@NotBlank @Size(max = 60) String label, @Size(max = 50) List<@Size(max = 60) String> options, boolean required, boolean searchable, boolean printable, boolean active, Integer sortOrder) {
    }

    record ValuesJson(@NotBlank @Size(max = 30) String target, UUID recordId, @Size(max = 100) Map<UUID, @Size(max = 500) String> values) {
    }

    private final CustomFieldService service;

    CustomFieldController(CustomFieldService service) {
        this.service = service;
    }

    @Operation(operationId = "getCustomFieldOptions", summary = "Where a field can go and the types", description = "Needs customfield.field.view.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listCustomFields", summary = "The business's custom fields", description = "Needs customfield.field.view.")
    @GetMapping
    List<DefView> list(@RequestParam(required = false) String target, @RequestParam(required = false) Boolean active) {
        return service.list(target, active);
    }

    @Operation(operationId = "createCustomField", summary = "Define a custom field", description = "Needs customfield.field.manage. The id makes a retry safe. Key, target and type can't change later.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DefView create(@Valid @RequestBody CreateJson body) {
        return service.create(new Create(body.id(), body.target(), body.key(), body.label(), body.type(), body.options(), body.required(), body.searchable(), body.printable()));
    }

    @Operation(operationId = "changeCustomField", summary = "Change a custom field or switch it on or off", description = "Needs customfield.field.manage; If-Match = version.")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    DefView change(@PathVariable UUID id, @RequestHeader("If-Match") String ifMatch, @Valid @RequestBody ChangeJson body) {
        return service.change(id, Versions.fromIfMatch(ifMatch), new Change(body.label(), body.options(), body.required(), body.searchable(), body.printable(), body.active(), body.sortOrder()));
    }

    @Operation(operationId = "getCustomFieldValues", summary = "The custom fields of a record with the values saved", description = "Needs customfield.field.view. printableOnly = just the printable fields that have a value (for documents).")
    @GetMapping("/values")
    ValuesView values(@RequestParam String target, @RequestParam UUID recordId, @RequestParam(required = false, defaultValue = "false") boolean printableOnly) {
        return service.values(target, recordId, printableOnly);
    }

    @Operation(operationId = "saveCustomFieldValues", summary = "Save custom field values on a record", description = "Needs customfield.value.edit. Blank clears a value; required fields must stay filled; a posted document can't change.")
    @PutMapping(path = "/values", consumes = MediaType.APPLICATION_JSON_VALUE)
    ValuesView save(@Valid @RequestBody ValuesJson body) {
        return service.save(body.target(), body.recordId(), body.values() == null ? new java.util.HashMap<>() : new java.util.HashMap<>(body.values()));
    }

    @Operation(operationId = "searchCustomFieldValues", summary = "Records whose value of a searchable field matches", description = "Needs customfield.field.view.")
    @GetMapping("/search")
    List<HitView> search(@RequestParam UUID fieldId, @RequestParam String q) {
        return service.search(fieldId, q);
    }
}
