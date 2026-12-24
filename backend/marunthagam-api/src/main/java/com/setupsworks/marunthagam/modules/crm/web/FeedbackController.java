package com.setupsworks.marunthagam.modules.crm.web;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.crm.service.FeedbackService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** ENG-02 (/crm/feedback): staff reading, following up and switching the links on. */
@RestController
@RequestMapping(path = "/api/v1/crm/feedback", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer feedback")
class FeedbackController {

    private final FeedbackService service;

    FeedbackController(FeedbackService service) {
        this.service = service;
    }

    @Operation(operationId = "listFeedback", summary = "Feedback received, with the summary", description = "Needs crm.feedback.view.")
    @GetMapping
    FeedbackService.Page list(@RequestParam(required = false) String status, @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(status, maxRating, branchId, page, size);
    }

    @Operation(operationId = "followUpFeedback", summary = "Mark feedback seen or resolved, with a note", description = "Needs crm.feedback.manage; If-Match = version.")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    FeedbackService.Row followUp(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody FeedbackService.FollowUp body) {
        return service.followUp(id, Versions.fromIfMatch(ifMatch), body);
    }

    @Operation(operationId = "getFeedbackSettings", summary = "Whether bills carry a feedback link", description = "Needs crm.feedback.view.")
    @GetMapping("/settings")
    FeedbackService.Settings settings() {
        return service.settings();
    }

    @Operation(operationId = "saveFeedbackSettings", summary = "Switch feedback links on or off", description = "Needs crm.feedback.manage.")
    @PutMapping(path = "/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    FeedbackService.Settings save(@RequestBody FeedbackService.Settings body) {
        return service.save(body);
    }
}
