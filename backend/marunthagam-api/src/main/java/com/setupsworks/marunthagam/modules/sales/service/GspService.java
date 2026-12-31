package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.GspConnection;
import com.setupsworks.marunthagam.modules.sales.domain.GspSecret;
import com.setupsworks.marunthagam.modules.sales.dto.request.EwayGeneratedRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GspConnectionRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GspHeaderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GspConnectionResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.GspConnectionMapper;
import com.setupsworks.marunthagam.modules.sales.repository.GspConnectionRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The GST provider connection (INT-01) and e-way bills made through it. */
@Service
public class GspService {

    private final GspConnectionRepository connections;
    private final GspConnectionMapper mapper;
    private final GspClient client;
    private final GspProperties properties;
    private final SensitiveFieldCipher cipher;
    private final EwayBillService eway;
    private final JsonMapper json;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    GspService(GspConnectionRepository connections, GspConnectionMapper mapper, GspClient client, GspProperties properties, SensitiveFieldCipher cipher, EwayBillService eway, JsonMapper json,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.connections = connections;
        this.mapper = mapper;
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
    public GspConnectionResponse view() {
        return connections.findByTenantId(TenantContext.requireTenantId()).map(mapper::toResponse)
                .orElse(new GspConnectionResponse(false, null, null, null, null, null, null, null, null, List.of()));
    }

    /** The key may be left out to keep the saved one. */
    @Transactional
    public GspConnectionResponse save(GspConnectionRequest in) {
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
        connections.lockKey("gsp-connection:" + tenant);
        GspConnection before = connections.findByTenantId(tenant).orElse(null);
        GspConnection.Addresses addresses = new GspConnection.Addresses(in.einvoiceUrl().strip(), ewayUrl, cancelUrl);
        String key = in.key() == null || in.key().isBlank() ? null : in.key().strip();
        // A saved key must never be sent to a new address without being typed again.
        boolean sameAddresses = before != null && before.goesTo(addresses);
        if (key == null && !sameAddresses) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_KEY_NEEDED", "Enter the key for this address.").setProperty("field", "key");
        }
        if (GspSecret.reserved(in.authHeader().strip())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_HEADER_INVALID", "The key can't go in the header " + in.authHeader().strip() + ".").setProperty("field", "authHeader");
        }
        if (!cipher.ready()) {
            throw new MarunthagamException(ErrorKind.UNAVAILABLE, "GSP_VAULT_NOT_READY", "The key can't be stored until the server's encryption key is set up.");
        }
        GspSecret saved = sameAddresses ? client.secret(before) : new GspSecret(key, Map.of());
        Map<String, String> headers = headers(in, saved.headers());
        SensitiveFieldCipher.Sealed sealed = cipher.seal(tenant, tenant, new GspSecret(key != null ? key : saved.key(), headers).text());
        GspConnection.Access access = new GspConnection.Access(in.authHeader().strip(), List.copyOf(headers.keySet()), sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId());
        UUID userId = TenantContext.userId().orElse(null);
        GspConnection connection = before;
        if (before == null) {
            connection = connections.save(new GspConnection(tenant, addresses, access, userId, clock.instant()));
        } else {
            before.change(addresses, access, userId, clock.instant());
        }
        connections.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GSP_CONNECTION, tenant, "GST provider connection saved"));
        return mapper.toResponse(connection);
    }

    /** The extra headers to keep: those sent, a missing value taken from the saved one. No list at all keeps every saved one. */
    private static Map<String, String> headers(GspConnectionRequest in, Map<String, String> saved) {
        if (in.extraHeaders() == null) {
            return saved;
        }
        if (in.extraHeaders().size() > GspSecret.MAX_HEADERS) {
            throw header("Give up to " + GspSecret.MAX_HEADERS + " more headers.");
        }
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>(Set.of(in.authHeader().strip().toLowerCase(Locale.ROOT)));
        for (GspHeaderRequest h : in.extraHeaders()) {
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
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_HEADER_INVALID", why).setProperty("field", "extraHeaders");
    }

    /** No transaction: the outcome is written by the client. */
    public GspConnectionResponse test() {
        try {
            client.test();
        } catch (MarunthagamException e) {
            if (!"GSP_PROVIDER_ERROR".equals(e.code())) {
                throw e;
            }
        }
        return connections.findByTenantId(TenantContext.requireTenantId()).map(mapper::toResponse).orElseThrow();
    }

    /** Sends a prepared e-way bill to the provider and records the number it gives back. */
    @Transactional
    public EwayBillDetailResponse generateEway(UUID billId, long version) {
        permissions.require(EwayBillService.VIEW); // the answer shows the bill
        GspConnection c = client.connection();
        if (c.getEwayUrl() == null) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_NOT_CONNECTED", "Add the provider's e-way bill address on the Integrations page.");
        }
        var current = eway.hold(billId);
        if (!"PREPARED".equals(current.status()) || current.version() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_NOT_PREPARED", "Only a prepared bill, as you last saw it, can be sent. Reload it and try again.");
        }
        JsonNode entry = json.readTree(eway.export(List.of(billId))).path("billLists").path(0);
        JsonNode answer = client.post(c, c.getEwayUrl(), json.writeValueAsString(entry));
        // The e-way portal's names, or the invoice portal's for the same three facts (R-77).
        String no = first(answer, "ewayBillNo", "EwbNo");
        LocalDate on = date(first(answer, "ewayBillDate", "EwbDt"));
        LocalDate until = date(first(answer, "validUpto", "EwbValidTill"));
        if (no.isBlank() || on == null || until == null) {
            throw client.failed("The provider's answer had no e-way bill number or dates.");
        }
        client.ok();
        return eway.recordGenerated(billId, new EwayGeneratedRequest(no, on, until), version);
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
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_ADDRESS_INVALID", problem).setProperty("field", field);
        }
    }
}
