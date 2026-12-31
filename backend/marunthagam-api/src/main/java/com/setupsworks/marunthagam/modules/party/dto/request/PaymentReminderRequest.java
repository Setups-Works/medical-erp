package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code daysBefore}: 0 = on the due date. {@code overdueEveryDays}: null for no overdue reminders. */
@Schema(name = "PartyReminderRequest")
public record PaymentReminderRequest(@NotNull @Size(min = 1, max = 5) List<@NotNull @Min(0) @Max(60) Integer> daysBefore,
        boolean viaInApp, boolean viaSms, boolean viaEmail, boolean viaWhatsapp, boolean whatsappOptIn,
        @Min(1) @Max(90) Integer overdueEveryDays) {
}
