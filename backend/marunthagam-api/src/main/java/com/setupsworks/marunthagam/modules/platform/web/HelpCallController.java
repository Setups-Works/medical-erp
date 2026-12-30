package com.setupsworks.marunthagam.modules.platform.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.service.HelpCallService;
import com.setupsworks.marunthagam.modules.platform.service.HelpCallService.HelpCall;
import com.setupsworks.marunthagam.modules.platform.service.HelpCallService.HelpCallPage;
import com.setupsworks.marunthagam.modules.platform.service.HelpCallService.Scheduled;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Set-up calls on /platform/onboarding, Marunthagam staff only: permissions are checked in the service. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/platform/onboarding/calls", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Set-up calls", description = "Marunthagam staff only (ADR-0020): the calls owners asked for in Set-up help.")
class HelpCallController {

    @Schema(name = "PlatformHelpCallScheduleRequest", description = "date and time are India time.")
    record ScheduleRequest(
            @NotNull(message = "Choose a helper.") UUID helperId,
            @NotNull(message = "Pick a day.") LocalDate date,
            @NotNull(message = "Pick a time.") @Pattern(regexp = "([01][0-9]|2[0-3]):[0-5][0-9]", message = "Pick a time.") String time) {
    }

    @Schema(name = "PlatformHelpCallCloseRequest")
    record CloseRequest(@NotBlank(message = "Say what happened.") @Size(max = 300) String outcome) {
    }

    private final HelpCallService service;

    HelpCallController(HelpCallService service) {
        this.service = service;
    }

    @Operation(summary = "Set-up calls owners asked for", description = "platform.customer.view; the full phone number and notes need platform.onboarding.manage. "
            + "Open ones come next call first; done=true lists the finished ones, latest first.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    HelpCallPage listHelpCalls(@RequestParam(defaultValue = "false") boolean done, @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.calls(done, page, size);
    }

    @Operation(summary = "Give a call a helper and a time, or move it", description = "platform.onboarding.manage. If-Match: its version. Emails the owner.")
    @ApiResponse(responseCode = "200", description = "The call, and whether the owner was emailed")
    @ApiResponse(responseCode = "400", description = "PLATFORM_HELP_CALL_TIME_INVALID, PLATFORM_ONBOARDING_HELPER_INVALID, field errors")
    @ApiResponse(responseCode = "404", description = "PLATFORM_HELP_CALL_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_HELP_CALL_CLOSED, COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/{id}/schedule", consumes = MediaType.APPLICATION_JSON_VALUE)
    Scheduled scheduleHelpCall(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ScheduleRequest r) {
        return service.schedule(id, r.helperId(), r.date(), LocalTime.parse(r.time()), Versions.fromIfMatch(ifMatch));
    }

    @Operation(summary = "Finish a call", description = "platform.onboarding.manage. If-Match: its version. The note is for staff; the owner can then ask for another call.")
    @ApiResponse(responseCode = "200", description = "The finished call")
    @ApiResponse(responseCode = "400", description = "PLATFORM_HELP_CALL_OUTCOME_INVALID, field errors")
    @ApiResponse(responseCode = "404", description = "PLATFORM_HELP_CALL_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_HELP_CALL_CLOSED, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/{id}/close", consumes = MediaType.APPLICATION_JSON_VALUE)
    HelpCall closeHelpCall(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CloseRequest r) {
        return service.close(id, r.outcome(), Versions.fromIfMatch(ifMatch));
    }
}
