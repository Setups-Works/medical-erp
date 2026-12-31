package com.setupsworks.marunthagam.modules.notification.web;

import com.setupsworks.marunthagam.modules.notification.service.NotificationChannelService;
import com.setupsworks.marunthagam.modules.notification.service.NotificationChannelService.ChannelStates;
import com.setupsworks.marunthagam.modules.notification.service.NotificationChannelService.MyChannelChoices;
import com.setupsworks.marunthagam.modules.notification.service.NotificationChannelService.RoleChannelChoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Which channels an alert also goes out on (ADM-04). Permissions are checked in the service; tenant and person from the token only. */
@RestController
@RequestMapping(path = "/api/v1/notification-channels", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Notification channels", description = "Email, SMS and WhatsApp as extra channels for alerts, per role or per person.")
class NotificationChannelController {

    record ChannelSwitchRequest(@NotNull(message = "Choose on or off.") Boolean enabled) {
    }

    private final NotificationChannelService service;

    NotificationChannelController(NotificationChannelService service) {
        this.service = service;
    }

    @Operation(summary = "The channels and whether each can send now")
    @ApiResponse(responseCode = "200", description = "Email, SMS and WhatsApp with availability and the reason when not")
    @GetMapping
    ChannelStates getChannels() {
        return service.channels();
    }

    @Operation(summary = "My own channel choices")
    @ApiResponse(responseCode = "200", description = "Every alert with the channels I get it on")
    @GetMapping("/mine")
    MyChannelChoices getMyChannelChoices() {
        return service.mine();
    }

    @Operation(summary = "Switch a channel on or off for one of my alerts")
    @ApiResponse(responseCode = "200", description = "My choices after the change")
    @ApiResponse(responseCode = "404", description = "NOTIFICATION_RULE_UNKNOWN, NOTIFICATION_CHANNEL_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "NOTIFICATION_CHANNEL_DISABLED: the channel can't send yet")
    @PutMapping(path = "/mine/{code}/{channel}", consumes = MediaType.APPLICATION_JSON_VALUE)
    MyChannelChoices setMyChannelChoice(@PathVariable String code, @PathVariable String channel,
            @Valid @RequestBody ChannelSwitchRequest r) {
        return service.setMine(code, channel, r.enabled());
    }

    @Operation(summary = "Which channels each role gets each alert on")
    @ApiResponse(responseCode = "200", description = "Per alert and role, the channels switched on")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/roles")
    RoleChannelChoices getRoleChannelChoices() {
        return service.roleChoices();
    }

    @Operation(summary = "Switch a channel on or off for an alert and a role")
    @ApiResponse(responseCode = "200", description = "The choices after the change")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "NOTIFICATION_ROLE_UNKNOWN, NOTIFICATION_RULE_UNKNOWN, NOTIFICATION_CHANNEL_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "NOTIFICATION_CHANNEL_DISABLED: the channel can't send yet")
    @PutMapping(path = "/roles/{role}/{code}/{channel}", consumes = MediaType.APPLICATION_JSON_VALUE)
    RoleChannelChoices setRoleChannelChoice(@PathVariable String role, @PathVariable String code,
            @PathVariable String channel, @Valid @RequestBody ChannelSwitchRequest r) {
        return service.setRole(role, code, channel, r.enabled());
    }
}
