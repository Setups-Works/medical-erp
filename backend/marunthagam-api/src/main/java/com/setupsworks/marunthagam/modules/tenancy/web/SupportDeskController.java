package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.tenancy.service.SupportDeskService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Support desk")
@RestController
class SupportDeskController {

    private static final String MINE = "/api/v1/support";
    private static final String QUEUE = "/api/v1/platform/support/tickets";

    @Schema(name = "SupportTicketRequest")
    record OpenRequest(@NotBlank(message = "Enter a subject.") @Size(max = 150) String subject,
            @NotBlank(message = "Choose a priority.") String priority,
            @NotBlank(message = "Describe the problem.") @Size(max = 4000) String body) {
    }

    @Schema(name = "SupportReplyRequest")
    record ReplyRequest(@NotBlank(message = "Write a message.") @Size(max = 4000) String body, boolean resolve) {
    }

    @Schema(name = "SupportRatingRequest")
    record RatingRequest(@Min(1) @Max(5) int rating, @Size(max = 500) String comment) {
    }

    private final SupportDeskService service;

    SupportDeskController(SupportDeskService service) {
        this.service = service;
    }

    @GetMapping(path = MINE + "/help", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.HelpCentre getHelpCentre() {
        return service.helpCentre();
    }

    @GetMapping(path = MINE + "/tickets", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Tickets listSupportTickets() {
        return service.mine();
    }

    @PostMapping(path = MINE + "/tickets", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread openSupportTicket(@Valid @RequestBody OpenRequest r) {
        return service.open(r.subject(), r.priority(), r.body());
    }

    @GetMapping(path = MINE + "/tickets/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread getSupportTicket(@PathVariable UUID id) {
        return service.thread(id);
    }

    @PostMapping(path = MINE + "/tickets/{id}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread replySupportTicket(@PathVariable UUID id, @Valid @RequestBody ReplyRequest r) {
        return service.reply(id, r.body());
    }

    @PostMapping(path = MINE + "/tickets/{id}/escalate", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread escalateSupportTicket(@PathVariable UUID id) {
        return service.escalate(id);
    }

    @PostMapping(path = MINE + "/tickets/{id}/rating", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread rateSupportTicket(@PathVariable UUID id, @Valid @RequestBody RatingRequest r) {
        return service.rate(id, r.rating(), r.comment());
    }

    @GetMapping(path = QUEUE, produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Tickets listSupportQueue() {
        return service.queue();
    }

    @GetMapping(path = QUEUE + "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread getSupportQueueTicket(@PathVariable UUID id) {
        return service.staffThread(id);
    }

    @PostMapping(path = QUEUE + "/{id}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    SupportDeskService.Thread answerSupportTicket(@PathVariable UUID id, @Valid @RequestBody ReplyRequest r) {
        return service.answer(id, r.body(), r.resolve());
    }
}
