package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.repository.GspStore;
import com.setupsworks.marunthagam.modules.sales.repository.GspStore.Connection;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The GST provider connection (INT-01) and e-way bills made through it. Needs sales.gsp.manage; e-way needs sales.eway.manage. */
@Service
public class GspService {

    static final String MANAGE = "sales.gsp.manage";

    @Schema(name = "GspConnection")
    public record View(boolean connected, String einvoiceUrl, String ewayUrl, String authHeader, Instant lastOkAt, String lastError, Instant lastErrorAt, Long version) {
    }

    public record Input(String einvoiceUrl, String ewayUrl, String authHeader, String key) {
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
                .orElse(new View(false, null, null, null, null, null, null, null));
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
        Connection before = store.find(tenant).orElse(null);
        String key = in.key() == null || in.key().isBlank() ? null : in.key().strip();
        // A saved key must never be sent to a new address without being typed again.
        if (key == null && (before == null || !before.einvoiceUrl().equals(in.einvoiceUrl().strip()) || !java.util.Objects.equals(before.ewayUrl(), ewayUrl))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "GSP_KEY_NEEDED", "Enter the key for this address.").setProperty("field", "key");
        }
        if (!cipher.ready()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "GSP_VAULT_NOT_READY", "The key can't be stored until the server's encryption key is set up.");
        }
        SensitiveFieldCipher.Sealed sealed = key != null ? cipher.seal(tenant, tenant, key)
                : new SensitiveFieldCipher.Sealed(before.secretCipher(), before.secretNonce(), before.wrappedKey(), before.keyId());
        store.save(tenant, in.einvoiceUrl().strip(), ewayUrl, in.authHeader().strip(), sealed, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GSP_CONNECTION, tenant, "GST provider connection saved"));
        return view(store.find(tenant).orElseThrow());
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
        return new View(true, c.einvoiceUrl(), c.ewayUrl(), c.authHeader(), c.lastOkAt(), c.lastError(), c.lastErrorAt(), c.version());
    }
}
