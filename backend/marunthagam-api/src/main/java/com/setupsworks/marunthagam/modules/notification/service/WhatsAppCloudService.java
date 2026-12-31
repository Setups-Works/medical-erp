package com.setupsworks.marunthagam.modules.notification.service;

import java.net.URI;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppMedia;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppMessageReceived;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.client.RestClientException;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The WhatsApp Business (Meta Cloud API) connection of each business: connect, test, send, delivery reports. Secrets are
 * sealed and never returned.
 */
@Service
public class WhatsAppCloudService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppCloudService.class);

    public static final String MANAGE = "notification.whatsapp.manage";

    @Schema(name = "WhatsAppConnection")
    public record Status(boolean connected, boolean enabled, String phoneNumberId, String language, String webhookPath,
            Instant lastOkAt, String lastError, long accepted, long delivered, long read, long failed) {
    }

    @Schema(name = "WhatsAppConnectionRequest")
    public record Connect(@NotBlank @Pattern(regexp = "[0-9]{5,40}") String phoneNumberId,
            @NotBlank @Pattern(regexp = "[a-z]{2}(_[A-Z]{2})?") String language,
            @NotBlank @Size(max = 600) String accessToken, @NotBlank @Size(max = 200) String appSecret,
            @NotBlank @Size(min = 8, max = 100) String verifyToken, boolean enabled) {
    }

    record Connection(UUID id, String phoneNumberId, String language, String token, String appSecret,
            String verifyToken, boolean enabled) {
    }

    private final JdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final RestClient http;
    private final String countryCode;
    private final ApplicationEventPublisher events;
    private final boolean insecureMedia;

    WhatsAppCloudService(JdbcTemplate jdbc, SensitiveFieldCipher cipher, PermissionChecker permissions,
            AuditRecorder audit, JsonMapper json, PlatformTransactionManager manager, Clock clock, ApplicationEventPublisher events,
            @Value("${meno.whatsapp.api-url:https://graph.facebook.com/v21.0}") String apiUrl,
            @Value("${meno.whatsapp.default-country-code:91}") String countryCode) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(apiUrl).requestFactory(factory).build();
        this.countryCode = countryCode;
        this.events = events;
        // Media addresses come from WhatsApp; plain http is followed only when the API itself is configured that way (tests).
        this.insecureMedia = apiUrl.startsWith("http://");
    }

    WhatsAppMedia.Media fetch(String mediaId, long maxBytes) {
        UUID tenantId = TenantContext.requireTenantId();
        Connection c = tx.execute(s -> jdbc.query("select * from whatsapp_connection where tenant_id = ?",
                (rs, i) -> open(tenantId, rs), tenantId).stream().findFirst().orElse(null));
        if (c == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "WHATSAPP_NOT_CONNECTED", "Connect WhatsApp Business first.");
        }
        try {
            JsonNode about = json.readTree(http.get().uri("/{id}", mediaId).header("Authorization", "Bearer " + c.token())
                    .retrieve().body(String.class));
            String url = about.path("url").asString("");
            if (about.path("file_size").asLong(0) > maxBytes || PublicUrlGuard.problem(url, insecureMedia) != null) {
                throw mediaFailed();
            }
            byte[] bytes = http.get().uri(URI.create(url)).header("Authorization", "Bearer " + c.token()).retrieve().body(byte[].class);
            if (bytes == null || bytes.length > maxBytes) {
                throw mediaFailed();
            }
            return new WhatsAppMedia.Media(about.path("mime_type").asString("application/octet-stream"), bytes);
        } catch (RestClientException e) {
            throw mediaFailed();
        }
    }

    private static MarunthagamException mediaFailed() {
        return new MarunthagamException(HttpStatus.BAD_GATEWAY, "WHATSAPP_MEDIA_FAILED", "WhatsApp did not give the file. Ask the customer to send it again.");
    }

    public Status status() {
        permissions.require(MANAGE);
        return read(TenantContext.requireTenantId());
    }

    private Status read(UUID tenantId) {
        return tx.execute(s -> {
            Map<String, Object> counts = jdbc.queryForMap("""
                    select count(*) as total, count(*) filter (where status in ('DELIVERED', 'READ')) as delivered,
                           count(*) filter (where status = 'READ') as seen,
                           count(*) filter (where status = 'FAILED') as failed
                      from whatsapp_delivery where tenant_id = ?""", tenantId);
            long total = ((Number) counts.get("total")).longValue();
            long delivered = ((Number) counts.get("delivered")).longValue();
            long seen = ((Number) counts.get("seen")).longValue();
            long failed = ((Number) counts.get("failed")).longValue();
            return jdbc.query("select * from whatsapp_connection where tenant_id = ?", (rs, i) -> {
                Timestamp ok = rs.getTimestamp("last_ok_at");
                return new Status(true, rs.getBoolean("enabled"), rs.getString("phone_number_id"),
                        rs.getString("language"), "/api/v1/public/whatsapp/" + rs.getObject("id"),
                        ok == null ? null : ok.toInstant(), rs.getString("last_error"), total, delivered, seen,
                        failed);
            }, tenantId).stream().findFirst().orElse(
                    new Status(false, false, null, "en", null, null, null, total, delivered, seen, failed));
        });
    }

    public Status connect(Connect in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            UUID existing = jdbc.query("select id from whatsapp_connection where tenant_id = ?",
                    (rs, i) -> rs.getObject("id", UUID.class), tenantId).stream().findFirst().orElse(id);
            var sealed = cipher.seal(tenantId, existing, String.join("\n", in.accessToken().strip(),
                    in.appSecret().strip(), in.verifyToken().strip()));
            jdbc.update("""
                    insert into whatsapp_connection (id, tenant_id, phone_number_id, language, secret_ciphertext,
                        secret_nonce, wrapped_data_key, wrapping_key_id, enabled, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (tenant_id) do update set phone_number_id = excluded.phone_number_id,
                        language = excluded.language, secret_ciphertext = excluded.secret_ciphertext,
                        secret_nonce = excluded.secret_nonce, wrapped_data_key = excluded.wrapped_data_key,
                        wrapping_key_id = excluded.wrapping_key_id, enabled = excluded.enabled, last_error = null,
                        updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                    existing, tenantId, in.phoneNumberId(), in.language(), sealed.ciphertext(), sealed.nonce(),
                    sealed.wrappedKey(), sealed.keyId(), in.enabled(), Timestamp.from(clock.instant()),
                    TenantContext.userId().orElse(null));
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, existing,
                    "Changed the WhatsApp connection"));
        });
        return read(tenantId);
    }

    /** Asks the provider about the number. No message is sent. */
    public Status test() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Connection c = connection(tenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT,
                "NOTIFICATION_WHATSAPP_NOT_CONNECTED", "Save the connection first."));
        try {
            http.get().uri("/{id}", c.phoneNumberId()).header("Authorization", "Bearer " + c.token()).retrieve()
                    .toBodilessEntity();
            outcome(tenantId, null);
        } catch (RuntimeException e) {
            outcome(tenantId, "WhatsApp refused these details or could not be reached.");
        }
        return read(tenantId);
    }

    private void outcome(UUID tenantId, String error) {
        tx.executeWithoutResult(s -> jdbc.update("""
                update whatsapp_connection set last_error = ?, last_ok_at = coalesce(?, last_ok_at)
                 where tenant_id = ?""", error, error == null ? Timestamp.from(clock.instant()) : null, tenantId));
    }

    Optional<Connection> connection(UUID tenantId) {
        return tx.execute(s -> jdbc.query("select * from whatsapp_connection where tenant_id = ?",
                (rs, i) -> open(tenantId, rs), tenantId).stream().findFirst());
    }

    /** True when this business has its own connection switched on. Does not open the secrets. */
    boolean connected(UUID tenantId) {
        return Boolean.TRUE.equals(tx.execute(s -> jdbc.queryForObject(
                "select exists (select 1 from whatsapp_connection where tenant_id = ? and enabled)", Boolean.class,
                tenantId)));
    }

    private Connection open(UUID tenantId, java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID id = rs.getObject("id", UUID.class);
        String[] secrets = cipher.open(tenantId, id, rs.getBytes("secret_ciphertext"), rs.getBytes("secret_nonce"),
                rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id")).split("\n", 3);
        return new Connection(id, rs.getString("phone_number_id"), rs.getString("language"), secrets[0], secrets[1],
                secrets[2], rs.getBoolean("enabled"));
    }

    void send(UUID tenantId, Connection c, String to, String template, List<String> parameters,
            WhatsAppSender.Document document) {
        String digits = to.replaceAll("[^0-9]", "");
        String number = digits.length() == 10 ? countryCode + digits : digits;
        String mediaId = document == null ? null : upload(c, document);
        String answer;
        try {
            answer = post(c, number, template, parameters, mediaId, document);
        } catch (HttpClientErrorException.BadRequest e) {
            if (mediaId == null) {
                throw e;
            }
            // Refused, so nothing was sent: most likely the template has no document header. The words still go.
            log.warn("WhatsApp refused the template {} with a document; sending it without", template);
            answer = post(c, number, template, parameters, null, null);
        }
        String messageId = json.readTree(answer).path("messages").path(0).path("id").asString("");
        if (!messageId.isEmpty()) {
            tx.executeWithoutResult(s -> jdbc.update("""
                    insert into whatsapp_delivery (tenant_id, provider_message_id, template, status, updated_at)
                    values (?, ?, ?, 'ACCEPTED', ?) on conflict do nothing""",
                    tenantId, messageId, template, Timestamp.from(clock.instant())));
        }
    }

    private String post(Connection c, String number, String template, List<String> parameters, String mediaId,
            WhatsAppSender.Document document) {
        var components = new java.util.ArrayList<Map<String, Object>>();
        if (mediaId != null) {
            components.add(Map.of("type", "header", "parameters", List.of(Map.of("type", "document", "document",
                    Map.of("id", mediaId, "filename", document.fileName())))));
        }
        components.add(Map.of("type", "body", "parameters", parameters.stream()
                .map(p -> Map.of("type", "text", "text", p)).toList()));
        var body = Map.of("messaging_product", "whatsapp", "to", number, "type", "template", "template",
                Map.of("name", template, "language", Map.of("code", c.language()), "components", components));
        return http.post().uri("/{id}/messages", c.phoneNumberId())
                .header("Authorization", "Bearer " + c.token()).contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().body(String.class);
    }

    /** Puts the file in the business's own WhatsApp media store. Null when that fails: the message goes without it. */
    private String upload(Connection c, WhatsAppSender.Document document) {
        var form = new MultipartBodyBuilder();
        form.part("messaging_product", "whatsapp");
        form.part("type", MediaType.APPLICATION_PDF_VALUE);
        form.part("file", new ByteArrayResource(document.content()) {
            @Override
            public String getFilename() {
                return document.fileName();
            }
        }, MediaType.APPLICATION_PDF);
        try {
            String answer = http.post().uri("/{id}/media", c.phoneNumberId())
                    .header("Authorization", "Bearer " + c.token()).contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form.build()).retrieve().body(String.class);
            String id = json.readTree(answer).path("id").asString("");
            return id.isEmpty() ? null : id;
        } catch (RestClientException e) {
            log.warn("WhatsApp did not take the document; sending the text only");
            return null;
        }
    }

    /** Meta's one-time check of the webhook address. Returns the challenge only for the right token. */
    public Optional<String> verify(UUID connectionId, String token, String challenge) {
        return byId(connectionId).filter(f -> token != null && challenge != null && MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8), f.connection().verifyToken().getBytes(StandardCharsets.UTF_8)))
                .map(f -> challenge);
    }

    /** Delivery reports. Accepted only when signed with the business's app secret. */
    public boolean receive(UUID connectionId, String signature, byte[] body) {
        var found = byId(connectionId).orElse(null);
        if (found == null || signature == null || !MessageDigest.isEqual(
                ("sha256=" + hmac(found.connection().appSecret(), body)).getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        JsonNode payload = json.readTree(body);
        TenantContext.callAs(found.tenantId(), null, () -> tx.execute(s -> {
            payload.path("entry").forEach(entry -> entry.path("changes").forEach(change -> {
                JsonNode value = change.path("value");
                value.path("statuses").forEach(status -> apply(found.tenantId(), status.path("id").asString(""),
                        status.path("status").asString("")));
                value.path("messages").forEach(message -> publish(found.tenantId(), value, message));
            }));
            return null;
        }));
        return true;
    }

    private void publish(UUID tenantId, JsonNode value, JsonNode message) {
        JsonNode media = message.has("image") ? message.path("image") : message.path("document");
        String text = message.path("text").path("body").asString(media.path("caption").asString(""));
        String mediaId = media.path("id").asString("");
        String id = message.path("id").asString("");
        String from = message.path("from").asString("");
        if (id.isEmpty() || from.isEmpty() || (text.isBlank() && mediaId.isEmpty())) {
            return;
        }
        events.publishEvent(new WhatsAppMessageReceived(tenantId, id, from,
                value.path("contacts").path(0).path("profile").path("name").asString(""), text, mediaId.isEmpty() ? null : mediaId));
    }

    /** Reports can arrive out of order, so a status never moves backwards. */
    void apply(UUID tenantId, String messageId, String status) {
        List<String> order = List.of("ACCEPTED", "SENT", "DELIVERED", "READ", "FAILED");
        String next = status.toUpperCase(java.util.Locale.ROOT);
        if (order.indexOf(next) <= 0) {
            return;
        }
        jdbc.update("""
                update whatsapp_delivery set status = ?, updated_at = ?
                 where tenant_id = ? and provider_message_id = ?
                   and array_position(array['ACCEPTED','SENT','DELIVERED','READ','FAILED'], status::text) < ?""",
                next, Timestamp.from(clock.instant()), tenantId, messageId, order.indexOf(next) + 1);
    }

    private record Found(UUID tenantId, Connection connection) {
    }

    /** The webhook has no signed-in user: the unguessable id in the address names the business. */
    private Optional<Found> byId(UUID connectionId) {
        return TenantContext.callAsSystem(() -> tx.execute(s -> jdbc.query(
                "select * from whatsapp_connection where id = ?", (rs, i) -> {
                    UUID tenantId = rs.getObject("tenant_id", UUID.class);
                    return new Found(tenantId, open(tenantId, rs));
                }, connectionId).stream().findFirst()));
    }

    private static String hmac(String secret, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signature check failed", e);
        }
    }
}
