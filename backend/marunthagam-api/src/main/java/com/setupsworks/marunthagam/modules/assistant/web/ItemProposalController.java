package com.setupsworks.marunthagam.modules.assistant.web;

import java.util.List;

import com.setupsworks.marunthagam.modules.assistant.service.ItemProposalService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** MKT-09 (/masters/items/ai-onboard): the AI reads bill lines and proposes medicines. It saves none. */
@RestController
@RequestMapping(path = "/api/v1/assistant/item-proposals", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Assistant")
class ItemProposalController {

    @Schema(name = "ItemProposalLineRequest")
    record LineJson(@Min(1) int row, @NotNull @Size(max = 100) List<@Size(max = 1000) String> cells) {
    }

    @Schema(name = "ItemProposalRequest")
    record ProposeJson(@NotNull @Size(max = 100) List<@Size(max = 1000) String> headings, @NotEmpty @Size(max = 100) List<@Valid @NotNull LineJson> lines) {
    }

    @Schema(name = "ItemProposalSwitch")
    record SwitchJson(@NotNull Boolean enabled) {
    }

    private final ItemProposalService service;

    ItemProposalController(ItemProposalService service) {
        this.service = service;
    }

    @Operation(operationId = "getItemProposalHome", summary = "Whether bills may be read with AI, and questions left today", description = "Needs assistant.items.propose.")
    @GetMapping
    ItemProposalService.Home home() {
        return service.home();
    }

    @Operation(operationId = "setItemProposals", summary = "Switch reading bills with AI on or off",
            description = "Needs assistant.items.propose and assistant.settings.manage. 409 ASSISTANT_DISABLED while the assistant itself is off.")
    @PutMapping(path = "/setting", consumes = MediaType.APPLICATION_JSON_VALUE)
    ItemProposalService.Home setEnabled(@Valid @RequestBody SwitchJson body) {
        return service.setEnabled(body.enabled());
    }

    @Operation(operationId = "proposeItems", summary = "Read bill lines and propose the medicines on them",
            description = "Needs assistant.items.propose. Saves no medicine. Counts as one question of the day. 403 ASSISTANT_ITEMS_OFF, "
                    + "422 ASSISTANT_ITEMS_INVALID, 429 ASSISTANT_QUOTA_EXCEEDED, 503 ASSISTANT_PROVIDER_UNAVAILABLE.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ItemProposalService.Proposals propose(@Valid @RequestBody ProposeJson body) {
        return service.propose(body.headings(), body.lines().stream().map(l -> new ItemProposalService.Line(l.row(), l.cells())).toList());
    }
}
