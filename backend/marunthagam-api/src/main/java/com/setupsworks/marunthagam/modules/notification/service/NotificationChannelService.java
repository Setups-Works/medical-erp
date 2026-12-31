package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.RecipientRoles;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore.RuleType;
import com.setupsworks.marunthagam.modules.notification.repository.NotificationChannelStore;
import com.setupsworks.marunthagam.modules.notification.repository.NotificationChannelStore.Channel;
import com.setupsworks.marunthagam.modules.notification.repository.NotificationChannelStore.Choice;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Which channels an alert also goes out on, besides the in-app notice (ADM-04: per user, role and channel). Email, SMS
 * and WhatsApp are opt-in, for a role (needs {@code notification.rule.manage}) or for oneself. A channel delivers only
 * when it is available: email needs the business to have switched alert email on and Marunthagam a mail server; SMS needs a
 * configured provider; WhatsApp has no provider yet and never delivers, which the page states. Nothing is faked: a
 * channel that cannot deliver cannot be switched on. Sending happens after the caller's transaction commits and a
 * failure never reaches the caller.
 */
@Service
public class NotificationChannelService {

    private static final Logger log = LoggerFactory.getLogger(NotificationChannelService.class);

    static final String EMAIL = "EMAIL";
    static final String SMS = "SMS";
    static final String WHATSAPP = "WHATSAPP";

    private final NotificationChannelStore store;
    private final AlertRuleStore types;
    private final RecipientRoles recipients;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final EmailSettingService emailSettings;
    private final EmailSender email;
    private final SmsSender sms;
    private final Clock clock;

    NotificationChannelService(NotificationChannelStore store, AlertRuleStore types, RecipientRoles recipients,
            PermissionChecker permissions, AuditRecorder audit, EmailSettingService emailSettings, EmailSender email,
            SmsSender sms, Clock clock) {
        this.store = store;
        this.types = types;
        this.recipients = recipients;
        this.permissions = permissions;
        this.audit = audit;
        this.emailSettings = emailSettings;
        this.email = email;
        this.sms = sms;
        this.clock = clock;
    }

    @Schema(name = "ChannelState")
    public record ChannelState(String code, String label, boolean available, String unavailableReason) {
    }

    @Schema(name = "ChannelStates")
    public record ChannelStates(List<ChannelState> channels) {
    }

    @Schema(name = "MyAlertChannels")
    public record MyAlertChannels(String code, String label, List<String> channels) {
    }

    @Schema(name = "MyChannelChoices")
    public record MyChannelChoices(List<MyAlertChannels> alerts) {
    }

    @Schema(name = "RoleChannelSelection")
    public record RoleChannelSelection(String role, List<String> channels) {
    }

    @Schema(name = "RoleAlertChannels")
    public record RoleAlertChannels(String code, String label, List<RoleChannelSelection> roles) {
    }

    @Schema(name = "RoleChannelChoices")
    public record RoleChannelChoices(List<RoleAlertChannels> alerts) {
    }

    @Transactional(readOnly = true)
    public ChannelStates channels() {
        return new ChannelStates(store.channels().stream().map(this::state).toList());
    }

    @Transactional(readOnly = true)
    public MyChannelChoices mine() {
        return mine(TenantContext.requireTenantId(), me());
    }

    @Transactional
    public MyChannelChoices setMine(String code, String channel, boolean enabled) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        change(tenantId, type(code), channel(channel), null, userId, "me", enabled);
        return mine(tenantId, userId);
    }

    @Transactional(readOnly = true)
    public RoleChannelChoices roleChoices() {
        permissions.require(AlertRuleService.VIEW);
        return roleChoices(TenantContext.requireTenantId());
    }

    @Transactional
    public RoleChannelChoices setRole(String role, String code, String channel, boolean enabled) {
        permissions.require(AlertRuleService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RecipientRoles.Role found = recipients.roles().stream().filter(r -> r.code().equals(role)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "NOTIFICATION_ROLE_UNKNOWN",
                        "This role doesn't exist."));
        change(tenantId, type(code), channel(channel), found.code(), null, found.label(), enabled);
        return roleChoices(tenantId);
    }

    /**
     * After the caller's transaction commits, sends the notice by every available channel this person opted in to
     * (their own choice or any of their roles'). Missing contact details are skipped. Never throws.
     */
    void fanOut(UUID tenantId, UUID userId, Notice notice) {
        Set<String> wanted = wanted(tenantId, userId, notice.kind());
        if (wanted.isEmpty()) {
            return;
        }
        RecipientRoles.Contact contact = recipients.contactOf(userId);
        if (contact == null) {
            return;
        }
        List<Runnable> sends = new ArrayList<>();
        if (wanted.contains(EMAIL) && contact.email() != null && emailSettings.canSend(EmailSettingService.Kind.ALERTS)) {
            String text = notice.title() + (notice.body() == null ? "" : "\n\n" + notice.body());
            sends.add(() -> email.send(new EmailSender.OutgoingEmail(contact.email(), notice.title(), text)
                    .using("NOTIFICATION_ALERT", EmailSender.values("title", notice.title(),
                            "message", notice.body() == null ? notice.title() : notice.body()))));
        }
        if (wanted.contains(SMS) && contact.mobile() != null && sms.ready(SmsSender.ALERT)) {
            sends.add(() -> sms.send(SmsSender.OutgoingSms.platform(SmsSender.ALERT, contact.mobile(), notice.title(), notice.title())));
        }
        if (sends.isEmpty()) {
            return;
        }
        Runnable all = () -> sends.forEach(s -> {
            try {
                s.run();
            } catch (RuntimeException e) {
                log.warn("alert channel send failed for kind {}", notice.kind(), e);
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    all.run();
                }
            });
        } else {
            all.run();
        }
    }

    private Set<String> wanted(UUID tenantId, UUID userId, String kind) {
        List<Choice> own = store.forPerson(tenantId, userId).stream().filter(c -> c.typeCode().equals(kind)).toList();
        if (own.isEmpty()) {
            return Set.of();
        }
        Set<String> held = recipients.rolesOf(userId);
        Set<String> out = new TreeSet<>();
        for (Choice c : own) {
            if (userId.equals(c.userId()) || (c.role() != null && held.contains(c.role()))) {
                out.add(c.channel());
            }
        }
        return out;
    }

    private ChannelState state(Channel c) {
        return switch (c.code()) {
            case EMAIL -> emailSettings.canSend(EmailSettingService.Kind.ALERTS)
                    ? new ChannelState(c.code(), c.label(), true, null)
                    : new ChannelState(c.code(), c.label(), false,
                            "Switch on alert emails in Email settings. Marunthagam also needs a mail server.");
            case SMS -> sms.ready(SmsSender.ALERT) ? new ChannelState(c.code(), c.label(), true, null)
                    : new ChannelState(c.code(), c.label(), false, sms.enabled() ? "Alerts by SMS need a registered (DLT) template, and there is none yet." : "No SMS provider is connected yet.");
            default -> new ChannelState(c.code(), c.label(), false, "No WhatsApp provider is connected yet.");
        };
    }

    private MyChannelChoices mine(UUID tenantId, UUID userId) {
        List<Choice> own = store.forPerson(tenantId, userId).stream().filter(c -> userId.equals(c.userId())).toList();
        return new MyChannelChoices(types.types().stream().map(t -> new MyAlertChannels(t.code(), t.label(),
                own.stream().filter(c -> c.typeCode().equals(t.code())).map(Choice::channel).sorted().toList()))
                .toList());
    }

    private RoleChannelChoices roleChoices(UUID tenantId) {
        List<Choice> all = store.forPerson(tenantId, me()).stream().filter(c -> c.role() != null).toList();
        List<RecipientRoles.Role> roles = recipients.roles();
        return new RoleChannelChoices(types.types().stream().map(t -> new RoleAlertChannels(t.code(), t.label(),
                roles.stream().map(r -> new RoleChannelSelection(r.code(), all.stream()
                        .filter(c -> c.typeCode().equals(t.code()) && r.code().equals(c.role()))
                        .map(Choice::channel).sorted().toList())).toList())).toList());
    }

    private void change(UUID tenantId, RuleType type, Channel channel, String role, UUID userId, String who,
            boolean enabled) {
        if (enabled && !state(channel).available()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "NOTIFICATION_CHANNEL_DISABLED",
                    "This channel can't send yet. " + state(channel).unavailableReason());
        }
        var changed = enabled
                ? store.insert(tenantId, Uuids.v7(), type.code(), channel.code(), role, userId,
                        TenantContext.userId().orElse(null), clock.instant())
                : store.delete(tenantId, type.code(), channel.code(), role, userId);
        changed.ifPresent(id -> audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ALERT_RULE, id,
                "Turned " + channel.label() + " for the " + type.label() + " alert " + (enabled ? "on" : "off")
                        + " for " + who)
                .before(Map.of("channel", channel.code(), "enabled", !enabled))
                .after(Map.of("channel", channel.code(), "enabled", enabled))));
    }

    private RuleType type(String code) {
        return types.type(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "NOTIFICATION_RULE_UNKNOWN",
                "This alert rule doesn't exist."));
    }

    private Channel channel(String code) {
        return store.channels().stream().filter(c -> c.code().equals(code)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "NOTIFICATION_CHANNEL_UNKNOWN",
                        "This channel doesn't exist."));
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in again."));
    }
}
