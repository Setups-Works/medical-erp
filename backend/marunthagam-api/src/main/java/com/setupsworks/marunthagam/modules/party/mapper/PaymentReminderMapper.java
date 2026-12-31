package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule.Schedule;
import com.setupsworks.marunthagam.modules.party.dto.response.PaymentReminderResponse;

import org.mapstruct.Mapper;

@Mapper
public interface PaymentReminderMapper {

    /** What the business can send to this party, and whether the party can receive email. */
    record Channels(boolean sms, boolean email, boolean whatsapp, boolean hasEmail) {
    }

    /** {@code rule} null: nothing set yet, so the form starts with the in-app notice ticked. */
    default PaymentReminderResponse toResponse(Party party, PaymentReminderRule rule, boolean featureOn,
            int overdueMaxSends, Channels channels) {
        boolean configured = rule != null && rule.isConfigured();
        Schedule s = rule == null ? new Schedule(List.of(), true, false, false, false, false, null)
                : new Schedule(rule.getDaysBefore(), !configured || rule.isViaInApp(), rule.isViaSms(),
                        rule.isViaEmail(), rule.isViaWhatsapp(), rule.isWhatsappOptIn(), rule.getOverdueEveryDays());
        return new PaymentReminderResponse(party.getId(), party.getType().name(), featureOn, configured,
                s.daysBefore(), s.viaInApp(), s.viaSms(), s.viaEmail(), s.viaWhatsapp(), s.whatsappOptIn(),
                s.overdueEveryDays(), overdueMaxSends, channels.sms(), channels.email(), channels.whatsapp(),
                channels.hasEmail(), party.getPhone() != null, rule == null ? 0 : rule.getVersion());
    }
}
