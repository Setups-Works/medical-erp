package com.setupsworks.marunthagam.modules.notification.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppMessageReceived;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which way a business sends WhatsApp, and its linked phone (ADR-0032). The phone's session lives in the
 * whatsapp-gateway; this side keeps the choice, the consent to the risk, the status and the daily limit.
 */
@Service
public class WhatsAppLinkedDeviceService {

    public static final String CLOUD_API = "CLOUD_API";
    public static final String LINKED_DEVICE = "LINKED_DEVICE";
    static final String MEDIA_PREFIX = "linked:";

    private static final Set<String> STATES = Set.of("DISCONNECTED", "PAIRING", "CONNECTED", "LOGGED_OUT");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\d{1,2}|message)}}");
    private static final Duration SIGNATURE_AGE = Duration.ofMinutes(5);

    @Schema(name = "WhatsAppLinkedDevice")
    public record View(String provider, boolean available, boolean linked, String status, String qr, String phoneLast4,
            int dailyLimit, int maxDailyLimit, long sentToday, String lastError) {
    }

    @Schema(name = "WhatsAppProviderRequest")
    public record ProviderRequest(@NotNull @jakarta.validation.constraints.Pattern(regexp = "CLOUD_API|LINKED_DEVICE") String provider) {
    }

    @Schema(name = "WhatsAppLinkRequest")
    public record LinkRequest(@AssertTrue boolean acceptRisk, @Min(1) @Max(2000) int dailyLimit) {
    }

    record Device(UUID id, String status, String phoneLast4, int dailyLimit, String lastError) {
    }

    private final JdbcTemplate jdbc;
    private final WhatsAppGatewayClient gateway;
    private final WhatsAppGatewayProperties properties;
    private final WhatsAppCloudService cloud;
    private final WhatsAppUsageService usage;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    WhatsAppLinkedDeviceService(JdbcTemplate jdbc, WhatsAppGatewayClient gateway, WhatsAppGatewayProperties properties,
            WhatsAppCloudService cloud, WhatsAppUsageService usage, PermissionChecker permissions, AuditRecorder audit,
            ApplicationEventPublisher events, JsonMapper json, PlatformTransactionManager manager, Clock clock) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.properties = properties;
        this.cloud = cloud;
        this.usage = usage;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    // ---------------------------------------------------------------- the page

    /** Asks the gateway while a phone is linked, so the QR code and the status are live even if a report was missed. */
    public View view() {
        permissions.require(WhatsAppCloudService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Device device = device(tenantId).orElse(null);
        String qr = null;
        String problem = null;
        if (device != null && properties.configured() && !device.status().equals("LOGGED_OUT")) {
            try {
                var live = gateway.status(device.id());
                qr = live.qr();
                state(tenantId, device.id(), live.state(), live.phone());
                device = device(tenantId).orElse(device);
            } catch (MarunthagamException e) {
                problem = e.getMessage();
            }
        }
        return new View(provider(tenantId), properties.configured(), device != null && !device.status().equals("LOGGED_OUT"),
                device == null ? "DISCONNECTED" : device.status(), qr, device == null ? null : device.phoneLast4(),
                device == null ? properties.defaultDailyLimit() : device.dailyLimit(), properties.maxDailyLimit(),
                tx.execute(s -> usage.sentToday(tenantId)), problem != null ? problem : device == null ? null : device.lastError());
    }

    public View choose(ProviderRequest in) {
        permissions.require(WhatsAppCloudService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.provider().equals(LINKED_DEVICE)) {
            requireAvailable();
        }
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    insert into whatsapp_channel (tenant_id, provider, updated_at, updated_by) values (?, ?, ?, ?)
                    on conflict (tenant_id) do update set provider = excluded.provider, updated_at = excluded.updated_at,
                        updated_by = excluded.updated_by""",
                    tenantId, in.provider(), now(), TenantContext.userId().orElse(null));
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, tenantId,
                    in.provider().equals(LINKED_DEVICE) ? "WhatsApp now goes through a linked phone" : "WhatsApp now goes through the Cloud API"));
        });
        return view();
    }

    /** Starts (or restarts) pairing; the QR code comes back on the view. */
    public View link(LinkRequest in) {
        permissions.require(WhatsAppCloudService.MANAGE);
        requireAvailable();
        if (in.dailyLimit() > properties.maxDailyLimit()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "WHATSAPP_DAILY_LIMIT_TOO_HIGH",
                    "The most this server allows is " + properties.maxDailyLimit() + " messages a day.").setProperty("field", "dailyLimit");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        UUID id = tx.execute(s -> {
            UUID device = jdbc.queryForObject("""
                    insert into whatsapp_linked_device (id, tenant_id, status, daily_limit, risk_accepted_at,
                        risk_accepted_by, updated_at, updated_by)
                    values (?, ?, 'DISCONNECTED', ?, ?, ?, ?, ?)
                    on conflict (tenant_id) do update set daily_limit = excluded.daily_limit,
                        risk_accepted_at = excluded.risk_accepted_at, risk_accepted_by = excluded.risk_accepted_by,
                        status = case when whatsapp_linked_device.status = 'LOGGED_OUT' then 'DISCONNECTED'
                                      else whatsapp_linked_device.status end,
                        last_error = null, updated_at = excluded.updated_at, updated_by = excluded.updated_by
                    returning id""", UUID.class, UUID.randomUUID(), tenantId, in.dailyLimit(), now(), by, now(), by);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, device,
                    "Linked a phone to send WhatsApp (risk accepted, " + in.dailyLimit() + " messages a day)"));
            return device;
        });
        var live = gateway.start(id);
        state(tenantId, id, live.state(), live.phone());
        return view();
    }

    /** Signs the phone out and destroys its keys in the gateway. */
    public View unlink() {
        permissions.require(WhatsAppCloudService.MANAGE);
        requireAvailable();
        UUID tenantId = TenantContext.requireTenantId();
        Device device = device(tenantId).orElse(null);
        if (device != null) {
            gateway.logout(device.id());
            tx.executeWithoutResult(s -> {
                jdbc.update("""
                        update whatsapp_linked_device set status = 'LOGGED_OUT', phone_last4 = null, updated_at = ?,
                            updated_by = ? where tenant_id = ?""", now(), TenantContext.userId().orElse(null), tenantId);
                audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SETTINGS, device.id(), "Unlinked the WhatsApp phone"));
            });
        }
        return view();
    }

    private void requireAvailable() {
        if (!properties.configured()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "WHATSAPP_GATEWAY_OFF",
                    "Linking a phone is not switched on for this server.");
        }
    }

    // ---------------------------------------------------------------- the sender's side

    String provider(UUID tenantId) {
        return tx.execute(s -> jdbc.queryForList("select provider from whatsapp_channel where tenant_id = ?",
                String.class, tenantId).stream().findFirst().orElse(CLOUD_API));
    }

    Optional<Device> device(UUID tenantId) {
        return tx.execute(s -> jdbc.query("select * from whatsapp_linked_device where tenant_id = ?",
                (rs, i) -> new Device(rs.getObject("id", UUID.class), rs.getString("status"), rs.getString("phone_last4"),
                        rs.getInt("daily_limit"), rs.getString("last_error")), tenantId).stream().findFirst());
    }

    /** True when a message can go now. */
    boolean ready(UUID tenantId) {
        return properties.configured() && device(tenantId).map(d -> d.status().equals("CONNECTED")).orElse(false);
    }

    /** The words that go out: the business's text for the template with the values filled in. */
    static String render(String body, List<String> parameters, String message) {
        Matcher m = PLACEHOLDER.matcher(body);
        StringBuilder text = new StringBuilder();
        while (m.find()) {
            // {{message}} is the whole text the sender wrote, for messages whose number of values varies.
            if (m.group(1).equals("message")) {
                m.appendReplacement(text, Matcher.quoteReplacement(message));
                continue;
            }
            int n = Integer.parseInt(m.group(1));
            if (n < 1 || n > parameters.size()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "WHATSAPP_TEMPLATE_PLACEHOLDER",
                        "The message text uses {{" + n + "}}, which this message does not have.");
            }
            m.appendReplacement(text, Matcher.quoteReplacement(parameters.get(n - 1)));
        }
        m.appendTail(text);
        return text.toString();
    }

    void send(UUID tenantId, Device device, String number, String template, String text,
            com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender.Document document) {
        String messageId = gateway.send(device.id(), number, text, document);
        if (!messageId.isEmpty()) {
            tx.executeWithoutResult(s -> jdbc.update("""
                    insert into whatsapp_delivery (tenant_id, provider_message_id, template, status, updated_at)
                    values (?, ?, ?, 'ACCEPTED', ?) on conflict do nothing""", tenantId, messageId, template, now()));
        }
    }

    WhatsAppGatewayClient gateway() {
        return gateway;
    }

    // ---------------------------------------------------------------- the gateway's reports

    /** Accepted only when signed with the shared secret a few minutes ago at most. */
    public boolean receive(UUID deviceId, String timestamp, String signature, byte[] body) {
        if (!signed(timestamp, signature, body)) {
            return false;
        }
        UUID tenantId = TenantContext.callAsSystem(() -> tx.execute(s -> jdbc.queryForList(
                "select tenant_id from whatsapp_linked_device where id = ?", UUID.class, deviceId).stream().findFirst().orElse(null)));
        if (tenantId == null) {
            return false;
        }
        JsonNode payload = json.readTree(body);
        TenantContext.callAs(tenantId, null, () -> tx.execute(s -> {
            payload.path("events").forEach(event -> apply(tenantId, deviceId, event));
            return null;
        }));
        return true;
    }

    private void apply(UUID tenantId, UUID deviceId, JsonNode event) {
        switch (event.path("type").asString("")) {
            case "STATE" -> state(tenantId, deviceId, event.path("state").asString(""), event.path("phone").asString(null));
            case "DELIVERY" -> cloud.apply(tenantId, event.path("messageId").asString(""), event.path("status").asString(""));
            case "MESSAGE" -> {
                String id = event.path("messageId").asString("");
                String from = event.path("from").asString("");
                String mediaId = event.path("mediaId").asString(null);
                if (!id.isEmpty() && !from.isEmpty()) {
                    events.publishEvent(new WhatsAppMessageReceived(tenantId, id, from, event.path("name").asString(""),
                            event.path("text").asString(""), mediaId == null ? null : MEDIA_PREFIX + mediaId));
                }
            }
            default -> {
                // A newer gateway may report things this version does not know.
            }
        }
    }

    /** An unlinked phone stays unlinked until someone links it again, whatever late reports say. */
    private void state(UUID tenantId, UUID deviceId, String state, String phone) {
        if (!STATES.contains(state)) {
            return;
        }
        String digits = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        String last4 = digits.length() < 4 ? null : digits.substring(digits.length() - 4);
        boolean connected = state.equals("CONNECTED");
        tx.executeWithoutResult(s -> jdbc.update("""
                update whatsapp_linked_device set status = ?, phone_last4 = coalesce(?, phone_last4),
                    connected_at = case when ? and status <> 'CONNECTED' then ? else connected_at end, updated_at = ?
                 where tenant_id = ? and id = ? and status <> 'LOGGED_OUT'""",
                state, last4, connected, now(), now(), tenantId, deviceId));
    }

    private boolean signed(String timestamp, String signature, byte[] body) {
        if (!properties.configured() || timestamp == null || signature == null || !timestamp.matches("[0-9]{1,15}")
                || Math.abs(clock.millis() - Long.parseLong(timestamp)) > SIGNATURE_AGE.toMillis()) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            String expected = "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signature check failed", e);
        }
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }
}
