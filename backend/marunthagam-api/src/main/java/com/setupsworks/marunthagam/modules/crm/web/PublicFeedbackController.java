package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.FeedbackService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/** ENG-02: the page behind the link on a bill. No account; the random token is the key. Rate-limited per IP. */
@RestController
@RequestMapping(path = "/api/v1/public/feedback/{token}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer feedback")
class PublicFeedbackController {

    private final FeedbackService service;

    PublicFeedbackController(FeedbackService service) {
        this.service = service;
    }

    @SecurityRequirements
    @Operation(operationId = "getPublicFeedbackForm", summary = "The form behind the link on a bill", description = "Public. 404 unknown, 410 closed.")
    @GetMapping
    FeedbackService.PublicForm publicForm(@PathVariable String token) {
        return service.publicForm(token);
    }

    @SecurityRequirements
    @Operation(operationId = "sendPublicFeedback", summary = "Send feedback once", description = "Public. The same answer again is accepted; another is refused.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    FeedbackService.PublicForm send(@PathVariable String token, @RequestBody FeedbackService.Answer body) {
        return service.submit(token, body);
    }
}
