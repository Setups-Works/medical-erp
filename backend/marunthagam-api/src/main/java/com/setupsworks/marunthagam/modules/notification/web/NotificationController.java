package com.setupsworks.marunthagam.modules.notification.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.service.NotificationCentreService;
import com.setupsworks.marunthagam.modules.notification.service.NotificationCentreService.MarkedRead;
import com.setupsworks.marunthagam.modules.notification.service.NotificationCentreService.NotificationPage;
import com.setupsworks.marunthagam.modules.notification.service.NotificationCentreService.UnreadCount;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's notification centre (NTF-01). Needs a signed-in person only; the tenant and the person come from the token. */
@Validated
@RestController
@RequestMapping(path = "/api/v1/notifications", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Notifications", description = "The signed-in person's in-app notifications.")
class NotificationController {

    private final NotificationCentreService service;

    NotificationController(NotificationCentreService service) {
        this.service = service;
    }

    @Operation(summary = "My notifications (page envelope)", description = "Newest first. unread=true keeps only "
            + "the ones not read yet. Every page also carries the unread count.")
    @ApiResponse(responseCode = "200", description = "One page of notifications")
    @GetMapping
    NotificationPage listNotifications(@RequestParam(defaultValue = "false") boolean unread,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(unread, page, size);
    }

    @Operation(summary = "How many notifications I haven't read")
    @ApiResponse(responseCode = "200", description = "The unread count")
    @GetMapping("/unread-count")
    UnreadCount unreadNotificationCount() {
        return service.unreadCount();
    }

    @Operation(summary = "Mark one notification read", description = "Already read is fine. Someone else's "
            + "notification is NOTIFICATION_NOT_FOUND.")
    @ApiResponse(responseCode = "204", description = "Marked read")
    @ApiResponse(responseCode = "404", description = "NOTIFICATION_NOT_FOUND")
    @PostMapping("/{id}/read")
    ResponseEntity<Void> markNotificationRead(@PathVariable UUID id) {
        service.markRead(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Mark all my notifications read")
    @ApiResponse(responseCode = "200", description = "How many were marked")
    @PostMapping("/read-all")
    MarkedRead markAllNotificationsRead() {
        return service.markAllRead();
    }
}
