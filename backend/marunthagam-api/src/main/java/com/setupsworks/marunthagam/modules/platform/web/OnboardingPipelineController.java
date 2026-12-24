package com.setupsworks.marunthagam.modules.platform.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.service.OnboardingPipelineService;
import com.setupsworks.marunthagam.modules.platform.service.OnboardingPipelineService.Business;
import com.setupsworks.marunthagam.modules.platform.service.OnboardingPipelineService.BusinessPage;
import com.setupsworks.marunthagam.modules.platform.service.OnboardingPipelineService.NudgeView;
import com.setupsworks.marunthagam.modules.platform.service.OnboardingPipelineService.Nudges;
import com.setupsworks.marunthagam.modules.platform.service.OnboardingPipelineService.Overview;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

/** /platform/onboarding (PLT-28), Marunthagam staff only: permissions are checked in the service. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/platform/onboarding", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Onboarding pipeline", description = "Marunthagam staff only (ADR-0020): businesses between sign-up and their first bills.")
class OnboardingPipelineController {

    @Schema(name = "OnboardingHelperRequest", description = "helperId null removes the helper.")
    record HelperRequest(UUID helperId) {
    }

    @Schema(name = "OnboardingNudgeRequest", description = "id is made by the client: sending it again sends no second message.")
    record NudgeRequest(
            @NotNull(message = "Send a message id.") UUID id,
            @NotBlank(message = "Choose a message.") @Size(max = 30) String template,
            @NotBlank(message = "Choose email or WhatsApp.") @Size(max = 10) String channel) {
    }

    private final OnboardingPipelineService service;

    OnboardingPipelineController(OnboardingPipelineService service) {
        this.service = service;
    }

    @Operation(summary = "Businesses per step, stuck ones and the sign-up funnel", description = "platform.customer.view. days: one of funnel.windows.")
    @ApiResponse(responseCode = "200", description = "Stages in order, the funnel and the staff who can help")
    @ApiResponse(responseCode = "400", description = "PLATFORM_ONBOARDING_PERIOD_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/overview")
    Overview getOnboardingOverview(@RequestParam(required = false) Integer days) {
        return service.overview(days);
    }

    @Operation(summary = "Businesses in set-up, longest without a move first",
            description = "platform.customer.view. Without a stage, businesses past their first bills are left out. Suspended businesses are never listed.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "PLATFORM_ONBOARDING_STAGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/businesses")
    BusinessPage listOnboardingBusinesses(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 30) String stage,
            @RequestParam(required = false) UUID helperId,
            @RequestParam(defaultValue = "false") boolean unassigned,
            @RequestParam(defaultValue = "false") boolean stuck,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.businesses(q, stage, helperId, unassigned, stuck, page, size);
    }

    @Operation(summary = "Choose who helps a business", description = "platform.onboarding.manage. If-Match: the business's version (0 when it never had a helper).")
    @ApiResponse(responseCode = "200", description = "The business after the change")
    @ApiResponse(responseCode = "400", description = "PLATFORM_ONBOARDING_HELPER_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/businesses/{id}/helper", consumes = MediaType.APPLICATION_JSON_VALUE)
    Business assignOnboardingHelper(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody HelperRequest r) {
        return service.assignHelper(id, r.helperId(), Versions.fromIfMatch(ifMatch));
    }

    @Operation(summary = "Messages that fit a business now, and those already sent", description = "platform.onboarding.manage. The owner's address is masked.")
    @ApiResponse(responseCode = "200", description = "Templates filled in, channels and history")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @GetMapping("/businesses/{id}/nudges")
    Nudges getOnboardingNudges(@PathVariable UUID id) {
        return service.nudges(id);
    }

    @Operation(summary = "Send the owner a set-up reminder", description = "platform.onboarding.manage.")
    @ApiResponse(responseCode = "200", description = "The message as recorded")
    @ApiResponse(responseCode = "400", description = "PLATFORM_NUDGE_TEMPLATE_INVALID, PLATFORM_NUDGE_CHANNEL_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_NUDGE_TOO_SOON, PLATFORM_NUDGE_CHANNEL_OFF, PLATFORM_NUDGE_NOT_NEEDED, PLATFORM_NUDGE_ID_USED")
    @PostMapping(path = "/businesses/{id}/nudges", consumes = MediaType.APPLICATION_JSON_VALUE)
    NudgeView sendOnboardingNudge(@PathVariable UUID id, @Valid @RequestBody NudgeRequest r) {
        return service.nudge(id, r.id(), r.template(), r.channel());
    }
}
