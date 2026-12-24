package com.setupsworks.marunthagam.modules.assistant.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.assistant.service.AssistantService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** AIA-01 (/assistant): read-only questions about the business's own figures. */
@RestController
@RequestMapping(path = "/api/v1/assistant", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Assistant")
class AssistantController {

    @Schema(name = "AssistantAskRequest")
    record AskJson(@Size(max = 1000) String text, UUID branchId) {
    }

    @Schema(name = "AssistantRatingRequest")
    record RatingJson(int rating, @Size(max = 300) String note) {
    }

    private final AssistantService service;

    AssistantController(AssistantService service) {
        this.service = service;
    }

    @Operation(operationId = "getAssistantHome", summary = "Whether it is on, questions left, suggestions and recent conversations", description = "Needs assistant.chat.use.")
    @GetMapping
    AssistantService.Home home() {
        return service.home();
    }

    @Operation(operationId = "getAssistantConversation", summary = "My conversation with its answers", description = "Needs assistant.chat.use.")
    @GetMapping("/conversations/{id}")
    AssistantService.Detail conversation(@PathVariable UUID id) {
        return service.conversation(id);
    }

    @Operation(operationId = "askAssistant", summary = "Ask a question", description = "Needs assistant.chat.use and an Idempotency-Key. The conversation id is made by the client. Read-only.")
    @PostMapping(path = "/conversations/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
    AssistantService.Answer ask(@PathVariable UUID id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @Valid @RequestBody AskJson body) {
        return service.ask(id, new AssistantService.Question(body.text(), body.branchId()), key);
    }

    @Operation(operationId = "hideAssistantConversation", summary = "Remove my conversation from the list", description = "Needs assistant.chat.use.")
    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hide(@PathVariable UUID id) {
        service.hide(id);
    }

    @Operation(operationId = "rateAssistantAnswer", summary = "Thumbs up or down", description = "Needs assistant.chat.use.")
    @PutMapping(path = "/messages/{id}/rating", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rate(@PathVariable UUID id, @Valid @RequestBody RatingJson body) {
        service.rate(id, body.rating(), body.note());
    }
}
