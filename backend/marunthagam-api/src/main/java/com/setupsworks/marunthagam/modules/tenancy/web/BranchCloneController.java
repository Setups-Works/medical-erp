package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.service.BranchCloneService;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchCloneService.CloneRequest;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchCloneService.History;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchCloneService.Options;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchCloneService.Preview;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchCloneService.RunView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Clone set-up (PLT-31, /admin/clone). */
@RestController
@RequestMapping(path = "/api/v1/branch-clone", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Clone set-up")
class BranchCloneController {

    record CloneJson(UUID id, UUID sourceBranchId, UUID targetBranchId, @Size(max = 20) List<@Size(max = 20) String> kinds) {
    }

    private final BranchCloneService service;

    BranchCloneController(BranchCloneService service) {
        this.service = service;
    }

    @Operation(operationId = "getCloneOptions", summary = "The branches, what can be cloned and what every branch already shares", description = "Needs tenancy.clone.view.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "previewClone", summary = "What a clone would copy, add or leave out", description = "Needs tenancy.clone.view. Changes nothing.")
    @GetMapping("/preview")
    Preview preview(@RequestParam UUID sourceBranchId, @RequestParam UUID targetBranchId) {
        return service.preview(sourceBranchId, targetBranchId);
    }

    @Operation(operationId = "cloneBranchSetup", summary = "Copy one branch's set-up to another", description = "Needs tenancy.clone.manage. The id makes a retry safe. Nothing is overwritten.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    RunView clone(@Valid @RequestBody CloneJson body) {
        return service.clone(new CloneRequest(body.id(), body.sourceBranchId(), body.targetBranchId(), body.kinds()));
    }

    @Operation(operationId = "listCloneHistory", summary = "Earlier clones, newest first", description = "Needs tenancy.clone.view.")
    @GetMapping("/history")
    History history(@RequestParam(required = false) Integer page) {
        return service.history(page);
    }
}
