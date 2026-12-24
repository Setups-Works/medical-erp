package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Fixed assets and their yearly depreciation, April to March, the first year by days held (ACX-04). */
@Service
public class FixedAssetService {

    @Schema(name = "DepreciationYear")
    public record Year(int fyYear, String opening, String depreciation, String closing, boolean booked) {
    }

    @Schema(name = "FixedAsset")
    public record Asset(UUID id, String name, String assetClass, LocalDate purchaseDate, String cost, String salvage, String method, String ratePct,
            String bookValue, List<Year> schedule) {
    }

    @Schema(name = "FixedAssetRequest")
    public record Input(UUID id, String name, String assetClass, LocalDate purchaseDate, @Schema(type = "string") BigDecimal cost, @Schema(type = "string") BigDecimal salvage, String method,
            @Schema(type = "string") BigDecimal ratePct, String paidFrom) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final JdbcTemplate jdbc;
    private final VoucherStore vouchers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    FixedAssetService(JdbcTemplate jdbc, VoucherStore vouchers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.vouchers = vouchers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private VoucherStore.Entry entry(UUID tenantId, String code, String side, BigDecimal amount) {
        return new VoucherStore.Entry(vouchers.systemLedger(tenantId, code, TenantContext.userId().orElse(null), clock.instant()), side, amount);
    }

    private void post(UUID tenantId, String type, LocalDate date, UUID sourceId, String narration, List<VoucherStore.Entry> entries) {
        vouchers.insert(tenantId, null, type, date, type, sourceId, narration, entries, TenantContext.userId().orElse(null), clock.instant());
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_ASSET_INVALID", message);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static int fyOf(LocalDate day) {
        return day.getMonthValue() >= 4 ? day.getYear() : day.getYear() - 1;
    }

    /** Up to 40 years, stopping at the salvage value. */
    static List<Year> schedule(LocalDate bought, BigDecimal cost, BigDecimal salvage, String method, BigDecimal ratePct, List<Integer> booked) {
        List<Year> years = new ArrayList<>();
        BigDecimal value = money(cost);
        BigDecimal floor = money(salvage);
        for (int fy = fyOf(bought); years.size() < 40 && value.compareTo(floor) > 0; fy++) {
            BigDecimal base = "SLM".equals(method) ? cost.subtract(salvage) : value;
            BigDecimal charge = base.multiply(ratePct).divide(HUNDRED, 4, RoundingMode.HALF_UP);
            if (fy == fyOf(bought)) {
                LocalDate next = LocalDate.of(fy + 1, 4, 1);
                long inYear = next.toEpochDay() - LocalDate.of(fy, 4, 1).toEpochDay();
                charge = charge.multiply(BigDecimal.valueOf(next.toEpochDay() - bought.toEpochDay())).divide(BigDecimal.valueOf(inYear), 4, RoundingMode.HALF_UP);
            }
            charge = money(charge).min(value.subtract(floor));
            if (charge.signum() <= 0) {
                break;
            }
            years.add(new Year(fy, value.toPlainString(), charge.toPlainString(), value.subtract(charge).toPlainString(), booked.contains(fy)));
            value = value.subtract(charge);
        }
        return years;
    }

    @Transactional(readOnly = true)
    public List<Asset> list() {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return jdbc.query("select * from fixed_asset where tenant_id = ? order by purchase_date desc, name", (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            LocalDate bought = rs.getDate("purchase_date").toLocalDate();
            BigDecimal cost = rs.getBigDecimal("cost");
            List<Integer> booked = jdbc.queryForList("select fy_year from fixed_asset_depreciation where tenant_id = ? and asset_id = ?", Integer.class, tenantId, id);
            BigDecimal charged = jdbc.queryForObject("select coalesce(sum(amount), 0) from fixed_asset_depreciation where tenant_id = ? and asset_id = ?", BigDecimal.class, tenantId, id);
            return new Asset(id, rs.getString("name"), rs.getString("asset_class"), bought, money(cost).toPlainString(),
                    money(rs.getBigDecimal("salvage")).toPlainString(), rs.getString("method"), rs.getBigDecimal("rate_pct").stripTrailingZeros().toPlainString(),
                    money(cost.subtract(charged)).toPlainString(),
                    schedule(bought, cost, rs.getBigDecimal("salvage"), rs.getString("method"), rs.getBigDecimal("rate_pct"), booked));
        }, tenantId);
    }

    /** Records the asset and its purchase voucher (Dr asset, Cr cash or bank). Repeating the same id changes nothing. */
    @Transactional
    public List<Asset> add(Input in) {
        permissions.require(JournalService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.name() == null || in.name().isBlank() || in.name().trim().length() > 120 || in.purchaseDate() == null
                || in.purchaseDate().isAfter(today()) || in.cost() == null || in.cost().signum() <= 0 || in.salvage() == null || in.salvage().signum() < 0
                || in.salvage().compareTo(in.cost()) >= 0 || in.ratePct() == null || in.ratePct().signum() <= 0 || in.ratePct().compareTo(HUNDRED) > 0
                || !("SLM".equals(in.method()) || "WDV".equals(in.method()))
                || !List.of("FURNITURE", "COMPUTERS", "COLD_STORAGE").contains(in.assetClass() == null ? "" : in.assetClass())
                || !List.of("CASH", "BANK_DEFAULT").contains(in.paidFrom() == null ? "" : in.paidFrom())) {
            throw bad("Check the name, date, cost, salvage value (below cost), method and rate.");
        }
        UUID by = TenantContext.userId().orElse(null);
        int made = jdbc.update("""
                insert into fixed_asset (id, tenant_id, name, asset_class, purchase_date, cost, salvage, method, rate_pct, paid_from, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing""", in.id(), tenantId, in.name().trim(), in.assetClass(),
                Date.valueOf(in.purchaseDate()), in.cost(), in.salvage(), in.method(), in.ratePct(), in.paidFrom(), by, by);
        if (made == 1) {
            post(tenantId, "ASSET_PURCHASE", in.purchaseDate(), in.id(), "Purchase of " + in.name().trim(),
                    List.of(entry(tenantId, in.assetClass(), "DR", in.cost()), entry(tenantId, in.paidFrom(), "CR", in.cost())));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FIXED_ASSET, in.id().toString(), "Added asset " + in.name().trim()));
        }
        return list();
    }

    /** Books the earliest unbooked year, once that year has ended. */
    @Transactional
    public List<Asset> depreciate(UUID id, int fyYear) {
        permissions.require(JournalService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        jdbc.queryForList("select id from fixed_asset where tenant_id = ? and id = ? for update", tenantId, id);
        Asset asset = list().stream().filter(a -> a.id().equals(id)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_ASSET_NOT_FOUND", "We couldn’t find that asset."));
        Year next = asset.schedule().stream().filter(y -> !y.booked()).findFirst().orElseThrow(() -> bad("Nothing is left to depreciate."));
        if (next.fyYear() != fyYear) {
            if (asset.schedule().stream().anyMatch(y -> y.fyYear() == fyYear && y.booked())) {
                return list();
            }
            throw bad("Book the earlier year first.");
        }
        LocalDate yearEnd = LocalDate.of(fyYear + 1, 3, 31);
        if (yearEnd.isAfter(today())) {
            throw bad("That financial year has not ended yet.");
        }
        UUID row = Uuids.v7();
        BigDecimal amount = new BigDecimal(next.depreciation());
        UUID by = TenantContext.userId().orElse(null);
        jdbc.update("insert into fixed_asset_depreciation (id, tenant_id, asset_id, fy_year, amount, created_by, updated_by) values (?, ?, ?, ?, ?, ?, ?)",
                row, tenantId, id, fyYear, amount, by, by);
        post(tenantId, "DEPRECIATION", yearEnd, row, "Depreciation on " + asset.name(),
                List.of(entry(tenantId, "DEPRECIATION", "DR", amount), entry(tenantId, asset.assetClass(), "CR", amount)));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FIXED_ASSET, id.toString(), "Booked depreciation for " + asset.name()));
        return list();
    }
}
