package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

/** Key versions, rotation dates and which secrets are set (SEC-03, SEC-04). Values are never read out. */
@Service
public class KeyInventoryService {

    private static final String VIEW = "platform.security.view";

    private record Ring(String name, String keyringProperty, String activeProperty) {
    }

    private record Secret(String name, String variable, String property) {
    }

    private static final List<Ring> RINGS = List.of(
            new Ring("Business bank accounts", "meno.payment.vault.wrapping-keyring", "meno.payment.vault.key-id"),
            new Ring("Patient and prescription data", "meno.compliance.vault.wrapping-keyring",
                    "meno.compliance.vault.key-id"),
            new Ring("Audit anchors and streams", "meno.audit.keyring", "meno.audit.key-id"));

    private static final List<Secret> SECRETS = List.of(
            new Secret("Database password", "MENO_DB_PASSWORD", "spring.datasource.password"),
            new Secret("Mail password", "MENO_MAIL_PASSWORD", "spring.mail.password"),
            new Secret("Bank account keys", "MENO_PAYMENT_VAULT_KEYRING", "meno.payment.vault.wrapping-keyring"),
            new Secret("Patient data keys", "MENO_COMPLIANCE_VAULT_KEYRING", "meno.compliance.vault.wrapping-keyring"),
            new Secret("Audit keys", "MENO_AUDIT_KEYRING", "meno.audit.keyring"),
            new Secret("License key pepper", "MENO_LICENSE_KEY_PEPPER", "meno.subscription.license.key-pepper"),
            new Secret("Purchase inbox secret", "MENO_PURCHASE_INBOX_SECRET", "MENO_PURCHASE_INBOX_SECRET"),
            new Secret("GSTIN lookup key", "MENO_GSTIN_API_KEY", "MENO_GSTIN_API_KEY"),
            new Secret("Medicine lookup key", "MENO_MEDICINE_API_KEY", "MENO_MEDICINE_API_KEY"),
            new Secret("openFDA key", "MENO_OPENFDA_API_KEY", "MENO_OPENFDA_API_KEY"));

    @Schema(name = "TenantKeyState")
    public record TenantKeyState(boolean enabled, boolean shredOnExit, long businesses, long destroyed) {
    }

    @Schema(name = "KeyRing")
    public record KeyRing(String name, String activeKeyId, List<String> keyIds) {
    }

    @Schema(name = "SecretState")
    public record SecretState(String name, String variable, boolean configured) {
    }

    /** {@code dueAt} is the last rotation plus the configured number of days. */
    @Schema(name = "VaultRotation")
    public record Rotation(String vault, Instant lastAt, int businesses, Instant dueAt, boolean overdue) {
    }

    @Schema(name = "KeyInventory")
    public record Inventory(int rotationDays, List<KeyRing> rings, List<Rotation> rotations, List<SecretState> secrets,
            TenantKeyState tenantKeys) {
    }

    private final Environment environment;
    private final JdbcTemplate jdbc;
    private final PlatformAccess access;
    private final Clock clock;

    KeyInventoryService(Environment environment, JdbcTemplate jdbc, PlatformAccess access, Clock clock) {
        this.environment = environment;
        this.jdbc = jdbc;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Inventory inventory() {
        access.require(VIEW);
        int days = environment.getProperty("meno.security.rotation-days", Integer.class, 365);
        Instant now = clock.instant();
        List<Rotation> rotations = jdbc.query("""
                select vault, max(at) as last_at, count(distinct tenant_id) as businesses
                from key_rotation where status = 'DONE' group by vault order by vault""", (rs, i) -> {
            Instant last = rs.getTimestamp("last_at").toInstant();
            Instant due = last.plus(Duration.ofDays(days));
            return new Rotation(rs.getString("vault"), last, rs.getInt("businesses"), due, due.isBefore(now));
        });
        return new Inventory(days, RINGS.stream().map(this::ring).toList(), rotations,
                SECRETS.stream().map(s -> new SecretState(s.name(), s.variable(), isSet(s.property()))).toList(),
                tenantKeys());
    }

    private TenantKeyState tenantKeys() {
        return jdbc.queryForObject("""
                select count(distinct tenant_id) filter (where wrapped_key is not null) as businesses,
                       count(*) filter (where wrapped_key is null) as destroyed
                  from tenant_data_key""", (rs, i) -> new TenantKeyState(
                environment.getProperty("meno.security.vault.per-tenant", Boolean.class, false),
                environment.getProperty("meno.security.vault.shred-on-exit", Boolean.class, false),
                rs.getLong("businesses"), rs.getLong("destroyed")));
    }

    /** Only the ids in front of each colon leave this method, never the key bytes. */
    private KeyRing ring(Ring r) {
        List<String> ids = Arrays.stream(environment.getProperty(r.keyringProperty(), "").split(";"))
                .map(String::trim).filter(e -> e.indexOf(':') > 0).map(e -> e.substring(0, e.indexOf(':'))).toList();
        return new KeyRing(r.name(), environment.getProperty(r.activeProperty(), "").trim(), ids);
    }

    private boolean isSet(String property) {
        return !environment.getProperty(property, "").isBlank();
    }
}
