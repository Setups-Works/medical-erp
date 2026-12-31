package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.domain.ZohoConnection;
import com.setupsworks.marunthagam.modules.accounting.dto.request.ZohoConnectionRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.ZohoSyncRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ZohoStatusResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.ZohoMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.Exported;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.ZohoConnectionRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.ZohoSyncedVoucherRepository;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * INT-15: sends each voucher to Zoho Books as a journal, once. Off until the business connects and switches it on.
 * Network calls run outside database transactions.
 */
@Service
public class ZohoSyncService {

    private static final Limit BATCH = Limit.of(100);

    /** The connection with its secrets opened, for one sync. */
    private record SignIn(String organisation, String clientId, String secret, String refresh) {
    }

    private record Line(UUID ledgerId, String side, BigDecimal amount) {
    }

    /** A voucher read in full, because it is sent after the transaction. */
    private record Unsent(UUID id, LocalDate date, String narration, List<Line> lines) {
    }

    private final ZohoConnectionRepository connections;
    private final ZohoSyncedVoucherRepository synced;
    private final VoucherRepository vouchers;
    private final LedgerAccountRepository ledgers;
    private final ZohoBooksClient zoho;
    private final SensitiveFieldCipher cipher;
    private final ZohoMapper mapper;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    ZohoSyncService(ZohoConnectionRepository connections, ZohoSyncedVoucherRepository synced,
            VoucherRepository vouchers, LedgerAccountRepository ledgers, ZohoBooksClient zoho,
            SensitiveFieldCipher cipher, ZohoMapper mapper, AuditRecorder audit, PlatformTransactionManager manager,
            Clock clock) {
        this.connections = connections;
        this.synced = synced;
        this.vouchers = vouchers;
        this.ledgers = ledgers;
        this.zoho = zoho;
        this.cipher = cipher;
        this.mapper = mapper;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    public ZohoStatusResponse status() {
        return read(TenantContext.requireTenantId());
    }

    private ZohoStatusResponse read(UUID tenantId) {
        return tx.execute(s -> {
            long sent = synced.countByKeyTenantId(tenantId);
            return connections.findByTenantId(tenantId).map(c -> mapper.toStatus(c, sent))
                    .orElseGet(() -> new ZohoStatusResponse(false, false, null, null, null, null, sent));
        });
    }

    /** Secrets are stored encrypted and never sent back. */
    public ZohoStatusResponse connect(ZohoConnectionRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = UUID.nameUUIDFromBytes(("zoho:" + tenantId).getBytes(StandardCharsets.UTF_8));
        tx.executeWithoutResult(s -> {
            ledgers.lock("zoho:" + tenantId);
            ZohoConnection connection = connections.findByTenantId(tenantId)
                    .orElseGet(() -> new ZohoConnection(id, tenantId));
            connection.connect(r.organisationId(), r.clientId().strip(), cipher.seal(tenantId, connection.getId(),
                    r.clientSecret().strip() + "\n" + r.refreshToken().strip()), r.enabled(),
                    TenantContext.userId().orElse(null), clock.instant());
            connections.saveAndFlush(connection);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, connection.getId(),
                    "Changed the Zoho Books connection"));
        });
        return read(tenantId);
    }

    /** Sends up to 100 vouchers not sent before; press again for the rest. */
    public ZohoStatusResponse sync(ZohoSyncRequest period) {
        UUID tenantId = TenantContext.requireTenantId();
        TallyExportService.requirePeriod(period.from(), period.to());
        SignIn signIn = signIn(tenantId).orElseThrow(() -> AccountingErrors.conflict("ACCOUNTING_ZOHO_OFF",
                "Connect Zoho Books and switch the sync on first."));
        List<Unsent> unsent = tx.execute(s -> vouchers.findUnsynced(tenantId, period.from(), period.to(), BATCH)
                .stream().map(ZohoSyncService::unsent).toList());
        Map<UUID, Exported> chart = tx.execute(s -> ledgers.findForExport(tenantId)).stream()
                .collect(Collectors.toMap(Exported::getId, Function.identity()));
        int sent = 0;
        try {
            String token = zoho.accessToken(signIn.clientId(), signIn.secret(), signIn.refresh());
            Map<String, String> accounts = zoho.chart(token, signIn.organisation());
            for (Unsent v : unsent) {
                String journal = send(token, signIn.organisation(), v, chart, accounts);
                tx.executeWithoutResult(s -> synced.add(tenantId, v.id(), journal, clock.instant()));
                sent++;
            }
            outcome(tenantId, null, sent);
        } catch (RuntimeException e) {
            // The provider's own message may echo request data, so only a plain reason is kept.
            outcome(tenantId, "Zoho Books refused or could not be reached after " + sent + " vouchers.", sent);
        }
        return read(tenantId);
    }

    private Optional<SignIn> signIn(UUID tenantId) {
        return tx.execute(s -> connections.findByTenantId(tenantId).filter(ZohoConnection::isEnabled).map(c -> {
            String[] secrets = cipher.open(tenantId, c.getId(), c.getCiphertext(), c.getNonce(), c.getWrappedKey(),
                    c.getKeyId()).split("\n", 2);
            return new SignIn(c.getOrganisationId(), c.getClientId(), secrets[0], secrets[1]);
        }));
    }

    private static Unsent unsent(Voucher v) {
        return new Unsent(v.getId(), v.getDate(), v.getNarration(), v.getEntries().stream()
                .map(e -> new Line(e.getLedgerId(), e.getSide(), e.getAmount())).toList());
    }

    /** Sends one voucher, making the accounts it needs that Zoho doesn't have; {@code accounts}: lower-case name to id. */
    private String send(String token, String organisation, Unsent v, Map<UUID, Exported> chart,
            Map<String, String> accounts) {
        List<ZohoBooksClient.Line> lines = v.lines().stream().map(line -> {
            Exported ledger = chart.get(line.ledgerId());
            String account = accounts.computeIfAbsent(ledger.getName().toLowerCase(Locale.ROOT),
                    name -> zoho.createAccount(token, organisation, ledger.getName(), accountType(ledger)));
            return new ZohoBooksClient.Line(account, "DR".equals(line.side()) ? "debit" : "credit",
                    AmountText.two(line.amount()));
        }).toList();
        return zoho.createJournal(token, organisation, v.date().toString(), v.id().toString(),
                v.narration() == null ? "" : v.narration(), lines);
    }

    private void outcome(UUID tenantId, String error, int sent) {
        tx.executeWithoutResult(s -> {
            connections.findByTenantId(tenantId).ifPresent(c -> {
                if (error == null) {
                    c.succeeded(clock.instant());
                } else {
                    c.failed(error);
                }
            });
            connections.flush();
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.SETTINGS, tenantId,
                    "Sent " + sent + " vouchers to Zoho Books"));
        });
    }

    private static String accountType(Exported ledger) {
        return switch (TallyGroups.of(ledger)) {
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
