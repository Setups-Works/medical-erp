package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code featureOn}: the tenant setting. {@code configured} is false while the party has no reminders (it may still have
 * a consent). The {@code ...Available} flags say what the business can send, {@code has...} what the party can receive.
 */
@Schema(name = "PartyReminderView")
public record PaymentReminderResponse(UUID partyId, String partyType, boolean featureOn, boolean configured,
        List<Integer> daysBefore, boolean viaInApp, boolean viaSms, boolean viaEmail, boolean viaWhatsapp,
        boolean whatsappOptIn, Integer overdueEveryDays, int overdueMaxSends, boolean smsAvailable,
        boolean emailAvailable, boolean whatsappAvailable, boolean hasEmail, boolean hasPhone, long version) {
}
