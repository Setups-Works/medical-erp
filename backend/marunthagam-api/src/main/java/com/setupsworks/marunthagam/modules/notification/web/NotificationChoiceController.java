package com.setupsworks.marunthagam.modules.notification.web;

import com.setupsworks.marunthagam.modules.notification.service.NotificationChoiceService;
import com.setupsworks.marunthagam.modules.notification.service.NotificationChoiceService.MyAlerts;
import com.setupsworks.marunthagam.modules.notification.service.NotificationChoiceService.RoleAlerts;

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

/** Who gets which alert (ADM-04). Permissions are checked in the service; tenant and person from the token only. */
@RestController
@RequestMapping(path = "/api/v1/notification-choices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Notification choices", description = "In-app alerts switched off per role or by a person for themselves.")
class NotificationChoiceController {

    record AlertSwitchRequest(@NotNull(message = "Choose on or off.") Boolean enabled) {
    }

    private final NotificationChoiceService service;

    NotificationChoiceController(NotificationChoiceService service) {
        this.service = service;
    }

    @Operation(summary = "My own alert choices")
    @ApiResponse(responseCode = "200", description = "Every alert with my choice")
    @GetMapping("/mine")
    MyAlerts getMyAlertChoices() {
        return service.mine();
    }

    @Operation(summary = "Switch one of my alerts on or off")
    @ApiResponse(responseCode = "200", description = "My choices after the change")
    @ApiResponse(responseCode = "404", description = "NOTIFICATION_RULE_UNKNOWN")
    @PutMapping(path = "/mine/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    MyAlerts setMyAlertChoice(@PathVariable String code, @Valid @RequestBody AlertSwitchRequest r) {
        return service.setMine(code, r.enabled());
    }

    @Operation(summary = "Which roles get which alert")
    @ApiResponse(responseCode = "200", description = "The roles, and per alert the roles that don't get it")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/roles")
    RoleAlerts getRoleAlertChoices() {
        return service.roleChoices();
    }

    @Operation(summary = "Switch an alert on or off for a role")
    @ApiResponse(responseCode = "200", description = "The choices after the change")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "NOTIFICATION_ROLE_UNKNOWN, NOTIFICATION_RULE_UNKNOWN")
    @PutMapping(path = "/roles/{role}/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    RoleAlerts setRoleAlertChoice(@PathVariable String role, @PathVariable String code,
            @Valid @RequestBody AlertSwitchRequest r) {
        return service.setRole(role, code, r.enabled());
    }
}
