package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.platform.repository.HelpCallStore;
import com.setupsworks.marunthagam.modules.platform.repository.HelpCallStore.Row;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Contact;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Helper;

import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Set-up calls owners asked for (AUT-14), handled by Marunthagam staff beside the onboarding pipeline (PLT-28): give a call a
 * helper and a time, which emails the owner, then finish it with a note for staff. Seeing them needs platform.customer.view,
 * with the phone number masked; handling needs platform.onboarding.manage. Every change is a {@code platform_change} row.
 */
@Service
public class HelpCallService {

    private static final DateTimeFormatter SPOKEN = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH);

    @Schema(name = "PlatformHelpCall")
    public record HelpCall(UUID id, UUID businessId, String businessName, String businessCode, String status, LocalDate preferredDate,
            String window, String phone, String language, String note, Instant requestedAt, UUID helperId, String helperName,
            Instant scheduledAt, Instant closedAt, String outcome, long version) {
    }

    @Schema(name = "PlatformHelpCallPage")
    public record HelpCallPage(List<HelpCall> items, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code emailedTo} is masked; {@code notEmailed} says why the owner got no email. One of the two is set. */
    @Schema(name = "PlatformHelpCallScheduled")
    public record Scheduled(HelpCall call, String emailedTo, String notEmailed) {
    }

    private final HelpCallStore store;
    private final OnboardingPipelineStore pipeline;
    private final OnboardingPipelineProperties props;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final EmailSender emails;
    private final Clock clock;

    HelpCallService(HelpCallStore store, OnboardingPipelineStore pipeline, OnboardingPipelineProperties props, PlatformAccess access,
            PlatformChangeLog changes, EmailSender emails, Clock clock) {
        this.store = store;
        this.pipeline = pipeline;
        this.props = props;
        this.access = access;
        this.changes = changes;
        this.emails = emails;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HelpCallPage calls(boolean done, int page, int size) {
        access.require(OnboardingPipelineService.VIEW);
        boolean full = access.has(OnboardingPipelineService.MANAGE);
        long total = store.count(done);
        return new HelpCallPage(store.page(done, page, size).stream().map(r -> view(r, full)).toList(), page, size, total,
                (int) ((total + size - 1) / size));
    }

    /** Also moves a call that already has a time. */
    @Transactional
    public Scheduled schedule(UUID id, UUID helperId, LocalDate date, LocalTime time, long version) {
        access.require(OnboardingPipelineService.MANAGE);
        Row row = open(id);
        ZonedDateTime at = ZonedDateTime.of(date, time, ZoneId.of(props.callZone()));
        Instant now = clock.instant();
        if (!at.toInstant().isAfter(now) || at.toInstant().isAfter(now.plus(Duration.ofDays(props.callMaxDays())))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_HELP_CALL_TIME_INVALID",
                    "Pick a time from now to " + props.callMaxDays() + " days ahead.").setProperty("field", "time");
        }
        Helper helper = pipeline.helpers().stream().filter(h -> h.id().equals(helperId)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_ONBOARDING_HELPER_INVALID",
                        "Choose a helper from the list.").setProperty("field", "helperId"));
        if (!store.schedule(id, version, helperId, at.toInstant())) {
            throw conflict();
        }
        String when = SPOKEN.format(at);
        changes.record("HELP_CALL", row.tenantId().toString(), summary("Set-up call with " + row.business() + " on " + when + " by " + helper.name()));
        String email = pipeline.contact(row.tenantId()).map(Contact::email).orElse(null);
        String why = !emails.enabled() ? "Email isn't set up on this server." : email == null ? "The owner has no email address." : null;
        if (why == null) {
            String last4 = row.phone().substring(row.phone().length() - 4);
            OutgoingEmail mail = new OutgoingEmail(email, "Your Marunthagam set-up call: " + when,
                    "Hello,\n\n" + helper.name() + " from Marunthagam will call you on " + when + " (India time), on the number ending "
                            + last4 + ".\n\nTo cancel, open " + props.linkBase().replaceAll("/+$", "") + "/onboarding/help/\n\nMarunthagam")
                    .using("SETUP_CALL", EmailSender.values("helper", helper.name(), "when", when, "lastDigits", last4),
                            props.linkBase().replaceAll("/+$", "") + "/onboarding/help/");
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    emails.send(mail);
                }
            });
        }
        return new Scheduled(view(store.find(id).orElseThrow(), true), why == null ? OnboardingPipelineService.maskEmail(email) : null, why);
    }

    @Transactional
    public HelpCall close(UUID id, String outcome, long version) {
        access.require(OnboardingPipelineService.MANAGE);
        Row row = open(id);
        String note = outcome == null ? "" : outcome.replaceAll("\\p{Cntrl}+", " ").strip();
        if (note.isEmpty() || note.length() > 300) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_HELP_CALL_OUTCOME_INVALID", "Say what happened, in up to 300 characters.")
                    .setProperty("field", "outcome");
        }
        if (!store.close(id, version, access.requireUserId(), note)) {
            throw conflict();
        }
        changes.record("HELP_CALL", row.tenantId().toString(), summary("Finished the set-up call request of " + row.business()));
        return view(store.find(id).orElseThrow(), true);
    }

    private Row open(UUID id) {
        Row row = store.find(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PLATFORM_HELP_CALL_NOT_FOUND",
                "This call request doesn't exist, or the owner cancelled it."));
        if ("DONE".equals(row.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PLATFORM_HELP_CALL_CLOSED", "This call is already finished.");
        }
        return row;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static String summary(String s) {
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    private static HelpCall view(Row r, boolean full) {
        return new HelpCall(r.id(), r.tenantId(), r.business(), r.code(), r.status(), r.preferredDate(), r.window(),
                full ? r.phone() : OnboardingPipelineService.maskMobile(r.phone()), r.language(), full ? r.note() : null, r.requestedAt(),
                r.helperId(), r.helperName(), r.scheduledAt(), r.closedAt(), full ? r.outcome() : null, r.version());
    }
}
