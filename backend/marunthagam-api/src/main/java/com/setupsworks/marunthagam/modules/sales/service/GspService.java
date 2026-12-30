package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.GspSecret;
import com.setupsworks.marunthagam.modules.sales.repository.GspStore;
import com.setupsworks.marunthagam.modules.sales.repository.GspStore.Connection;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The GST provider connection (INT-01) and e-way bills made through it. Needs sales.gsp.manage; e-way needs sales.eway.manage. */
@Service
public class GspService {

    static final String MANAGE = "sales.gsp.manage";

    @Schema(name = "GspConnection")
    public record View(boolean connected, String einvoiceUrl, String ewayUrl, String authHeader, Instant lastOkAt, String lastError, Instant lastErrorAt, Long version, String cancelUrl,
            List<String> extraHeaders) {
    }

    public record Input(String einvoiceUrl, String ewayUrl, String authHeader, String key, String cancelUrl, List<Header> extraHeaders) {
    }

    /** One more header the provider wants; without a value the saved one is kept. */
    @Schema(name = "GspHeader")
    public record Header(@NotBlank(message = "Enter the header's name.") @Size(max = 60) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_-]*$", message = "Use letters, digits, - and _.") String name,
            @Size(max = 500) @Pattern(regexp = "^[\\x20-\\x7E]*$", message = "Use plain letters, digits and signs.") String value) {
    }

    private final GspStore store;
    private final GspClient client;
    private final GspProperties properties;
    private final SensitiveFieldCipher cipher;
    private final EwayBillService eway;
    private final JsonMapper json;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    GspService(GspStore store, GspClient client, GspProperties properties, SensitiveFieldCipher cipher, EwayBillService eway, JsonMapper json,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.client = client;
        this.properties = properties;
        this.cipher = cipher;
        this.eway = eway;
        this.json = json;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View view() {
        permissions.require(MANAGE);
        return store.find(TenantContext.requireTenantId()).map(GspService::view)
                .orElse(new View(false, null, null, null, null, null, null, null, null, List.of()));
    }

    /** The key may be left out to keep the saved one. */
    @Transactional
    public View save(Input in) {
        permissions.require(MANAGE);
        UUID tenant = TenantContext.requireTenantId();
        check(in.einvoiceUrl(), "einvoiceUrl");
        String ewayUrl = in.ewayUrl() == null || in.ewayUrl().isBlank() ? null : in.ewayUrl().strip();
        if (ewayUrl != null) {
            check(ewayUrl, "ewayUrl");
        }
        String cancelUrl = in.cancelUrl() == null || in.cancelUrl().isBlank() ? null : in.cancelUrl().strip();
        if (cancelUrl != null) {
            check(cancelUrl, "cancelUrl");
        }
        Connection before = store.find(tenant).orElse(null);
        String key = in.key() == null || in.key().isBlank() ? null : in.key().strip();
        // A saved key must never be sent to a new address without being typed again.
        boolean sameAddresses = before != null && before.einvoiceUrl().equals(in.einvoiceUrl().strip()) && Objects.equals(before.ewayUrl(), ewayUrl)
                && Objects.equals(before.cancelUrl(), cancelUrl);
        if (key == null && !sameAddresses) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "GSP_KEY_NEEDED", "Enter the key for this address.").setProperty("field", "key");
        }
        if (GspSecret.reserved(in.authHeader().strip())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "GSP_HEADER_INVALID", "The key can't go in the header " + in.authHeader().strip() + ".").setProperty("field", "authHeader");
        }
        if (!cipher.ready()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "GSP_VAULT_NOT_READY", "The key can't be stored until the server's encryption key is set up.");
        }
        GspSecret saved = sameAddresses ? client.secret(before) : new GspSecret(key, Map.of());
        Map<String, String> headers = headers(in, saved.headers());
        SensitiveFieldCipher.Sealed sealed = cipher.seal(tenant, tenant, new GspSecret(key != null ? key : saved.key(), headers).text());
        store.save(tenant, in.einvoiceUrl().strip(), ewayUrl, cancelUrl, in.authHeader().strip(), List.copyOf(headers.keySet()), sealed, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GSP_CONNECTION, tenant, "GST provider connection saved"));
        return view(store.find(tenant).orElseThrow());
    }

    /** The extra headers to keep: those sent, a missing value taken from the saved one. No list at all keeps every saved one. */
    private static Map<String, String> headers(Input in, Map<String, String> saved) {
        if (in.extraHeaders() == null) {
            return saved;
        }
        if (in.extraHeaders().size() > GspSecret.MAX_HEADERS) {
            throw header("Give up to " + GspSecret.MAX_HEADERS + " more headers.");
        }
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>(Set.of(in.authHeader().strip().toLowerCase(Locale.ROOT)));
        for (Header h : in.extraHeaders()) {
            String name = h.name().strip();
            String value = h.value() == null || h.value().isBlank() ? saved.get(name) : h.value().strip();
            if (!GspSecret.HEADER_NAME.matcher(name).matches() || GspSecret.reserved(name)) {
                throw header("The header " + name + " can't be set here.");
            }
            if (!seen.add(name.toLowerCase(Locale.ROOT))) {
                throw header("The header " + name + " is given twice.");
            }
            if (value == null || !GspSecret.HEADER_VALUE.matcher(value).matches()) {
                throw header("Enter the value of the header " + name + ".");
            }
            out.put(name, value);
        }
        return out;
    }

    private static MarunthagamException header(String why) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "GSP_HEADER_INVALID", why).setProperty("field", "extraHeaders");
    }

    /** No transaction: the outcome is written by the client. */
    public View test() {
        permissions.require(MANAGE);
        try {
            client.test();
        } catch (MarunthagamException e) {
            if (!"GSP_PROVIDER_ERROR".equals(e.code())) {
                throw e;
            }
        }
        return store.find(TenantContext.requireTenantId()).map(GspService::view).orElseThrow();
    }

    /** Sends a prepared e-way bill to the provider and records the number it gives back. */
    @Transactional
    public EwayBillService.Detail generateEway(UUID billId, String ifMatch) {
        permissions.require(EwayBillService.MANAGE);
        Connection c = client.connection();
        if (c.ewayUrl() == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "GSP_NOT_CONNECTED", "Add the provider's e-way bill address on the Integrations page.");
        }
        var current = eway.get(billId);
        if (!"PREPARED".equals(current.status()) || current.version() != Versions.fromIfMatch(ifMatch)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_NOT_PREPARED", "Only a prepared bill, as you last saw it, can be sent. Reload it and try again.");
        }
        JsonNode entry = json.readTree(eway.export(List.of(billId))).path("billLists").path(0);
        JsonNode answer = client.post(c, c.ewayUrl(), json.writeValueAsString(entry));
        // The e-way portal's names, or the invoice portal's for the same three facts (R-77).
        String no = first(answer, "ewayBillNo", "EwbNo");
        LocalDate on = date(first(answer, "ewayBillDate", "EwbDt"));
        LocalDate until = date(first(answer, "validUpto", "EwbValidTill"));
        if (no.isBlank() || on == null || until == null) {
            throw client.failed("The provider's answer had no e-way bill number or dates.");
        }
        client.ok();
        return eway.recordGenerated(billId, no, on, until, ifMatch);
    }

    private static String first(JsonNode answer, String name, String other) {
        String value = answer.path(name).asString("");
        return value.isBlank() ? answer.path(other).asString("") : value;
    }

    /** dd/MM/yyyy (e-way portal) or yyyy-MM-dd (invoice portal), optionally followed by a time. */
    private static LocalDate date(String text) {
        try {
            String day = text.length() < 10 ? text : text.substring(0, 10);
            return LocalDate.parse(day, day.indexOf('-') == 4 ? DateTimeFormatter.ISO_LOCAL_DATE : DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private void check(String url, String field) {
        String problem = PublicUrlGuard.problem(url, properties.allowInsecure());
        if (problem != null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "GSP_ADDRESS_INVALID", problem).setProperty("field", field);
        }
    }

    private static View view(Connection c) {
        return new View(true, c.einvoiceUrl(), c.ewayUrl(), c.authHeader(), c.lastOkAt(), c.lastError(), c.lastErrorAt(), c.version(), c.cancelUrl(), c.extraHeaders());
    }
}
