package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.OverrideRequest;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.OverrideView;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.PolicyChange;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.PolicyEntity;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.PushPage;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.PushRequest;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.PushView;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.RecordView;
import com.setupsworks.marunthagam.modules.tenancy.service.CentralControlService.Status;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Head-office control for chains (PLT-29, /admin/central-control). */
@RestController
@RequestMapping(path = "/api/v1/central-control", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Head-office control")
class CentralControlController {

    record PushJson(UUID id, @Size(max = 20) String entity, @Size(max = 200) List<UUID> branchIds, @Size(max = 200) String note) {
    }

    record PolicyJson(@Size(max = 100) List<PolicyChange> changes) {
    }

    record OverrideJson(UUID id, UUID branchId, @Size(max = 20) String entity, @Size(max = 100) String entityId, @Size(max = 40) String field, @Size(max = 200) String value) {
    }

    private final CentralControlService service;

    CentralControlController(CentralControlService service) {
        this.service = service;
    }

    @Operation(operationId = "getCentralControl", summary = "What head office manages, the outlets and which fields an outlet may override", description = "Needs central.control.view.")
    @GetMapping
    Status status() {
        return service.status();
    }

    @Operation(operationId = "pushCentralData", summary = "Push central data to outlets", description = "Needs central.control.manage. The id makes a retry safe. No outlets listed = every outlet except head office.")
    @PostMapping(path = "/pushes", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    PushView push(@Valid @RequestBody PushJson body) {
        return service.push(new PushRequest(body.id(), body.entity(), body.branchIds(), body.note()));
    }

    @Operation(operationId = "listCentralPushes", summary = "The push log: every push and, per outlet, whether it has it", description = "Needs central.control.view.")
    @GetMapping("/pushes")
    PushPage pushes(@RequestParam(required = false) String entity, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.pushes(entity, branchId, page, size);
    }

    @Operation(operationId = "saveOutletPolicy", summary = "Choose which fields an outlet may override", description = "Needs central.control.manage. Turning a field off removes the overrides already set on it.")
    @PutMapping(path = "/policy", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<PolicyEntity> savePolicy(@Valid @RequestBody PolicyJson body) {
        return service.savePolicy(body.changes());
    }

    @Operation(operationId = "listCentralRecords", summary = "Find a central record to override", description = "Needs central.control.view.")
    @GetMapping("/records")
    List<RecordView> records(@RequestParam String entity, @RequestParam(required = false) String q) {
        return service.records(entity, q);
    }

    @Operation(operationId = "listOutletOverrides", summary = "What outlets have changed for themselves", description = "Needs central.control.view.")
    @GetMapping("/overrides")
    List<OverrideView> overrides(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String entity) {
        return service.overrides(branchId, entity);
    }

    @Operation(operationId = "setOutletOverride", summary = "Change a field for one outlet", description = "Needs central.override.set. Only for a field head office allowed; the same field of the same record at the same outlet is replaced.")
    @PostMapping(path = "/overrides", consumes = MediaType.APPLICATION_JSON_VALUE)
    OverrideView override(@Valid @RequestBody OverrideJson body) {
        return service.override(new OverrideRequest(body.id(), body.branchId(), body.entity(), body.entityId(), body.field(), body.value()));
    }

    @Operation(operationId = "clearOutletOverride", summary = "Remove an outlet's override", description = "Needs central.control.manage.")
    @DeleteMapping("/overrides/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear(@PathVariable UUID id) {
        service.clear(id);
    }
}
