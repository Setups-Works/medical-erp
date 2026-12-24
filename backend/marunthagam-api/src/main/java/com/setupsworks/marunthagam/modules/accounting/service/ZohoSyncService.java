package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherExportQueries;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherExportQueries.Ledger;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * INT-15: sends each voucher to Zoho Books as a journal, once. Off until the business connects and switches it on.
 * Network calls run outside database transactions.
 */
@Service
public class ZohoSyncService {

    public static final String MANAGE = "accounting.integration.manage";
    private static final int BATCH = 100;

    @Schema(name = "ZohoStatus")
    public record Status(boolean connected, boolean enabled, String organisationId, String clientId, Instant lastOkAt,
            String lastError, long synced) {
    }

    @Schema(name = "ZohoConnectionRequest")
    public record Connect(@NotBlank @Pattern(regexp = "[0-9]{1,40}") String organisationId,
            @NotBlank @Size(max = 120) String clientId, @NotBlank @Size(max = 200) String clientSecret,
            @NotBlank @Size(max = 200) String refreshToken, boolean enabled) {
    }

    @Schema(name = "ZohoSyncRequest")
    public record Period(@NotNull LocalDate from, @NotNull LocalDate to) {
    }

    private record Connection(String organisation, String clientId, String secret, String refresh, boolean enabled) {
    }

    private final JdbcTemplate jdbc;
    private final VoucherExportQueries queries;
    private final ZohoBooksClient zoho;
    private final SensitiveFieldCipher cipher;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    ZohoSyncService(JdbcTemplate jdbc, VoucherExportQueries queries, ZohoBooksClient zoho,
            SensitiveFieldCipher cipher, PermissionChecker permissions, AuditRecorder audit,
            PlatformTransactionManager manager, Clock clock) {
        this.jdbc = jdbc;
        this.queries = queries;
        this.zoho = zoho;
        this.cipher = cipher;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    public Status status() {
        permissions.require(MANAGE);
        return read(TenantContext.requireTenantId());
    }

    private Status read(UUID tenantId) {
        return tx.execute(s -> {
            long synced = jdbc.queryForObject("select count(*) from zoho_synced_voucher where tenant_id = ?",
                    Long.class, tenantId);
            return jdbc.query("select * from zoho_connection where tenant_id = ?", (rs, i) -> {
                Timestamp ok = rs.getTimestamp("last_ok_at");
                return new Status(true, rs.getBoolean("enabled"), rs.getString("organisation_id"),
                        rs.getString("client_id"), ok == null ? null : ok.toInstant(), rs.getString("last_error"),
                        synced);
            }, tenantId).stream().findFirst().orElse(new Status(false, false, null, null, null, null, synced));
        });
    }

    /** Secrets are stored encrypted and never sent back. */
    public Status connect(Connect in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = UUID.nameUUIDFromBytes(("zoho:" + tenantId).getBytes(StandardCharsets.UTF_8));
        tx.executeWithoutResult(s -> {
            var sealed = cipher.seal(tenantId, id, in.clientSecret().strip() + "\n" + in.refreshToken().strip());
            jdbc.update("""
                    insert into zoho_connection (id, tenant_id, organisation_id, client_id, secret_ciphertext,
                        secret_nonce, wrapped_data_key, wrapping_key_id, enabled, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (tenant_id) do update set organisation_id = excluded.organisation_id,
                        client_id = excluded.client_id, secret_ciphertext = excluded.secret_ciphertext,
                        secret_nonce = excluded.secret_nonce, wrapped_data_key = excluded.wrapped_data_key,
                        wrapping_key_id = excluded.wrapping_key_id, enabled = excluded.enabled, last_error = null,
                        updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                    id, tenantId, in.organisationId(), in.clientId().strip(), sealed.ciphertext(), sealed.nonce(),
                    sealed.wrappedKey(), sealed.keyId(), in.enabled(), Timestamp.from(clock.instant()),
                    TenantContext.userId().orElse(null));
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, id,
                    "Changed the Zoho Books connection"));
        });
        return read(tenantId);
    }

    private Connection connection(UUID tenantId) {
        return tx.execute(s -> jdbc.query("select * from zoho_connection where tenant_id = ?", (rs, i) -> {
            String[] secrets = cipher.open(tenantId, rs.getObject("id", UUID.class),
                    rs.getBytes("secret_ciphertext"), rs.getBytes("secret_nonce"), rs.getBytes("wrapped_data_key"),
                    rs.getString("wrapping_key_id")).split("\n", 2);
            return new Connection(rs.getString("organisation_id"), rs.getString("client_id"), secrets[0], secrets[1],
                    rs.getBoolean("enabled"));
        }, tenantId).stream().findFirst().orElse(null));
    }

    /** Sends up to {@value #BATCH} vouchers not sent before; press again for the rest. */
    public Status sync(Period period) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        TallyExportService.requirePeriod(period.from(), period.to());
        Connection c = connection(tenantId);
        if (c == null || !c.enabled()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_ZOHO_OFF",
                    "Connect Zoho Books and switch the sync on first.");
        }
        var vouchers = tx.execute(s -> queries.vouchers(tenantId, period.from(), period.to(), true, BATCH));
        Map<UUID, Ledger> ledgers = tx.execute(s -> queries.ledgers(tenantId)).stream()
                .collect(Collectors.toMap(Ledger::id, l -> l));
        int sent = 0;
        try {
            String token = zoho.accessToken(c.clientId(), c.secret(), c.refresh());
            Map<String, String> chart = zoho.chart(token, c.organisation());
            for (var v : vouchers) {
                var lines = v.lines().stream().map(line -> {
                    Ledger ledger = ledgers.get(line.ledgerId());
                    String id = chart.computeIfAbsent(ledger.name().toLowerCase(java.util.Locale.ROOT),
                            name -> zoho.createAccount(token, c.organisation(), ledger.name(), accountType(ledger)));
                    return new ZohoBooksClient.Line(id, "DR".equals(line.side()) ? "debit" : "credit",
                            line.amount().setScale(2, RoundingMode.HALF_UP).toPlainString());
                }).toList();
                String journal = zoho.createJournal(token, c.organisation(), v.date().toString(), v.id().toString(),
                        v.narration() == null ? "" : v.narration(), lines);
                tx.executeWithoutResult(s -> jdbc.update("""
                        insert into zoho_synced_voucher (tenant_id, voucher_id, zoho_journal_id, synced_at)
                        values (?, ?, ?, ?) on conflict do nothing""",
                        tenantId, v.id(), journal, Timestamp.from(clock.instant())));
                sent++;
            }
            outcome(tenantId, null, sent);
        } catch (RuntimeException e) {
            // The provider's own message may echo request data, so only a plain reason is kept.
            outcome(tenantId, "Zoho Books refused or could not be reached after " + sent + " vouchers.", sent);
        }
        return read(tenantId);
    }

    private void outcome(UUID tenantId, String error, int sent) {
        Timestamp now = Timestamp.from(clock.instant());
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    update zoho_connection set last_error = ?, last_ok_at = coalesce(?, last_ok_at)
                     where tenant_id = ?""", error, error == null ? now : null, tenantId);
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.SETTINGS, tenantId,
                    "Sent " + sent + " vouchers to Zoho Books"));
        });
    }

    private static String accountType(Ledger l) {
        return switch (TallyExportService.group(l)) {
            case "Cash-in-Hand" -> "cash";
            case "Bank Accounts" -> "bank";
            case "Sales Accounts", "Direct Incomes", "Indirect Incomes" -> "income";
            case "Purchase Accounts", "Direct Expenses", "Indirect Expenses" -> "expense";
            case "Capital Account" -> "equity";
            case "Sundry Creditors", "Duties & Taxes", "Current Liabilities" -> "other_current_liability";
            default -> "other_current_asset";
        };
    }
}
