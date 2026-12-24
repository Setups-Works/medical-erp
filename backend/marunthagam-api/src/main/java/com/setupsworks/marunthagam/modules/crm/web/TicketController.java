package com.setupsworks.marunthagam.modules.crm.web;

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
import com.setupsworks.marunthagam.modules.crm.service.TicketService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** CRM-07 (/crm/tickets): support tickets. */
@RestController
@RequestMapping(path = "/api/v1/crm/tickets", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Support tickets")
class TicketController {

    private final TicketService service;

    TicketController(TicketService service) {
        this.service = service;
    }

    @Operation(operationId = "getTicketOptions", summary = "Categories, priorities, statuses and people", description = "Needs crm.ticket.view.")
    @GetMapping("/options")
    TicketService.Options options() {
        return service.options();
    }

    @Operation(operationId = "listTickets", summary = "Tickets, the most urgent first", description = "Needs crm.ticket.view. status=ACTIVE means not resolved or closed.")
    @GetMapping
    TicketService.Page list(@RequestParam(required = false) String status, @RequestParam(required = false) String priority, @RequestParam(required = false) UUID assigneeId,
            @RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(status, priority, assigneeId, q, page, size);
    }

    @Operation(operationId = "getTicket", summary = "One ticket with its history", description = "Needs crm.ticket.view.")
    @GetMapping("/{id}")
    TicketService.Detail get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "openTicket", summary = "Open a ticket", description = "Needs crm.ticket.manage. The id makes a retry safe.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    TicketService.Detail create(@RequestBody TicketService.Create body) {
        return service.create(body);
    }

    @Operation(operationId = "changeTicket", summary = "Change, assign, resolve, close or reopen a ticket", description = "Needs crm.ticket.manage; If-Match = version.")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    TicketService.Detail change(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody TicketService.Change body) {
        return service.change(id, Versions.fromIfMatch(ifMatch), body);
    }

    @Operation(operationId = "addTicketNote", summary = "Add a note to a ticket", description = "Needs crm.ticket.manage. The id makes a retry safe.")
    @PostMapping(path = "/{id}/notes", consumes = MediaType.APPLICATION_JSON_VALUE)
    TicketService.Detail addNote(@PathVariable UUID id, @RequestBody TicketService.AddNote body) {
        return service.addNote(id, body);
    }
}
