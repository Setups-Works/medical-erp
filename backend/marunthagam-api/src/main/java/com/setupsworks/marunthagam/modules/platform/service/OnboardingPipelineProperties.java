package com.setupsworks.marunthagam.modules.platform.service;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The onboarding pipeline's thresholds (PLT-28). Operating choices, not law, so they are configuration.
 *
 * @param stuckDays       a business that is not live and has not moved for this many days counts as stuck
 * @param firstBills      the bills that finish the funnel
 * @param nudgeGapHours   the shortest time between two messages to the same business
 * @param windows         the sign-up periods (days) the funnel offers; the first is the default
 * @param whatsappEnabled off by default: WhatsApp needs the owner's opt-in, which sign-up does not ask for (R-72)
 * @param callZone        the time zone set-up calls are arranged in
 * @param callMaxDays     how far ahead a set-up call may be arranged
 * @param linkBase        the web app's address, for the links in messages
 */
@Validated
@ConfigurationProperties("meno.platform.onboarding")
public record OnboardingPipelineProperties(
        @DefaultValue("7") @Min(1) @Max(365) int stuckDays,
        @DefaultValue("100") @Min(1) @Max(100000) int firstBills,
        @DefaultValue("24") @Min(1) @Max(720) int nudgeGapHours,
        @DefaultValue({ "90", "30", "365" }) @NotEmpty List<@Min(1) @Max(3650) Integer> windows,
        @DefaultValue("false") boolean whatsappEnabled,
        @DefaultValue("Asia/Kolkata") @NotBlank String callZone,
        @DefaultValue("60") @Min(1) @Max(365) int callMaxDays,
        @DefaultValue("http://localhost:3000") @NotBlank String linkBase) {
}
