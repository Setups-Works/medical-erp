package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.api.Tds;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.api.CommissionFigures;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Commission vouchers (RPT-21). A posted voucher is never edited; cancelling posts the reversal. */
@Service
public class CommissionVoucherService {

    public static final String VIEW = "reporting.commission.view";
    public static final String POST = "accounting.commission.post";
    private static final String SOURCE = "COMMISSION";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Schema(name = "CommissionVoucher")
    public record View(UUID id, int number, String payeeType, String payeeName, LocalDate date, LocalDate from,
            LocalDate to, String baseAmount, String percent, String commission, String tdsPercent, String tdsAmount,
            String payable, String status, String side) {
    }

    @Schema(name = "CommissionPayee")
    /** {@code percent} is the master's; null when only some of their customers have one. */
    public record Payee(UUID id, String name, String percent, String payeeType) {
    }

    public record Create(UUID id, String payeeType, UUID salesmanId, String agentName, LocalDate date, LocalDate from,
            LocalDate to, BigDecimal baseAmount, BigDecimal percent, UUID agentId, String side) {
    }

    private final JdbcTemplate jdbc;
    private final VoucherStore vouchers;
    private final CommissionFigures figures;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CommissionVoucherService(JdbcTemplate jdbc, VoucherStore vouchers, CommissionFigures figures,
            SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.jdbc = jdbc;
        this.vouchers = vouchers;
        this.figures = figures;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private static final RowMapper<View> ROW = (rs, i) -> {
        BigDecimal commission = rs.getBigDecimal("commission");
        BigDecimal tds = rs.getBigDecimal("tds_amount");
        return new View(rs.getObject("id", UUID.class), rs.getInt("doc_no"), rs.getString("payee_type"),
                rs.getString("payee_name"), rs.getObject("voucher_date", LocalDate.class),
                rs.getObject("from_date", LocalDate.class), rs.getObject("to_date", LocalDate.class),
                money(rs.getBigDecimal("base_amount")), rs.getBigDecimal("percent").toPlainString(),
                money(commission), rs.getBigDecimal("tds_percent").toPlainString(), money(tds),
                money(commission.subtract(tds)), rs.getString("status"),
                rs.getString("side"));
    };

    @Transactional(readOnly = true)
    public List<View> list() {
        permissions.require(VIEW);
        return jdbc.query("select * from commission_voucher where tenant_id = ? order by doc_no desc limit 200", ROW,
                TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public List<Payee> payees() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        List<Payee> out = new ArrayList<>();
        for (var type : CommissionFigures.Payee.values()) {
            for (var line : figures.lines(tenantId, type, null, null, today, today)) {
                boolean earns = positive(line.masterPercent()) || line.customers().stream().anyMatch(c -> positive(c.percent()));
                if (line.active() && earns) {
                    out.add(new Payee(line.payeeId(), line.name(),
                            line.masterPercent() == null ? null : line.masterPercent().toPlainString(), type.name()));
                }
            }
        }
        return out;
    }

    private static boolean positive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    @Transactional
    public View post(Create in) {
        permissions.require(POST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        // One poster at a time per business: the number, the overlap check and the TDS total depend on it.
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", SOURCE + tenantId);
        List<View> replay = jdbc.query("select * from commission_voucher where tenant_id = ? and id = ?", ROW,
                tenantId, in.id());
        if (!replay.isEmpty()) {
            return replay.get(0);
        }
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        LocalDate date = in.date() == null ? today : in.date();
        if (in.from().isAfter(in.to()) || in.to().isAfter(date) || date.isAfter(today)) {
            throw bad("Choose a period that has ended, and a voucher date from its last day up to today.");
        }
        boolean salesman = "SALESMAN".equals(in.payeeType());
        if (!salesman && !"AGENT".equals(in.payeeType())) {
            throw bad("Choose a salesman or an agent.");
        }
        UUID salesmanId = salesman ? in.salesmanId() : null;
        UUID agentId = salesman ? null : in.agentId();
        String side = in.side() == null ? "SALES" : in.side();
        boolean purchase = "PURCHASE".equals(side);
        if (purchase && salesman) {
            throw bad("Commission on purchases is paid to an agent.");
        }
        String name;
        BigDecimal base;
        BigDecimal percent;
        BigDecimal commission;
        if (salesman || agentId != null) {
            var type = salesman ? CommissionFigures.Payee.SALESMAN : CommissionFigures.Payee.AGENT;
            UUID payeeId = salesman ? salesmanId : agentId;
            var line = payeeId == null ? null
                    : figures.lines(tenantId, type, payeeId, null, in.from(), in.to()).stream().findFirst().orElse(null);
            if (line == null) {
                throw bad(salesman ? "Choose a salesman." : "Choose an agent.");
            }
            name = line.name();
            if (purchase) {
                // Purchases are not assigned to agents, so the amount is typed; the percent defaults to the master's.
                percent = in.percent() == null ? line.masterPercent() : in.percent();
                base = in.baseAmount();
                commission = percentOf(base, percent);
            } else {
                base = line.netSales();
                commission = line.commission();
                percent = appliedPercent(line);
            }
        } else {
            name = in.agentName() == null ? "" : in.agentName().trim();
            percent = in.percent();
            base = in.baseAmount();
            commission = percentOf(base, percent);
        }
        if (name.isEmpty() || base == null || percent == null || base.signum() <= 0 || percent.signum() <= 0
                || percent.compareTo(HUNDRED) > 0) {
            throw bad("There is no commission to post: enter a name, an amount above zero and a percent.");
        }
        if (commission == null || commission.signum() <= 0) {
            throw bad("The commission works out to nothing.");
        }
        Integer overlap = jdbc.queryForObject("""
                select count(*) from commission_voucher
                 where tenant_id = ? and status = 'POSTED' and payee_type = ?
                   and (lower(payee_name) = lower(?) or salesman_id = ? or agent_id = ?)
                   and from_date <= ? and to_date >= ? and side = ?""", Integer.class, tenantId, in.payeeType(), name, salesmanId,
                agentId, Date.valueOf(in.to()), Date.valueOf(in.from()), side);
        if (overlap != null && overlap > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_COMMISSION_OVERLAP",
                    "A voucher already covers part of this period for them.");
        }
        LocalDate yearStart = LocalDate.of(date.getMonthValue() >= Month.APRIL.getValue() ? date.getYear()
                : date.getYear() - 1, Month.APRIL, 1);
        BigDecimal before = jdbc.queryForObject("""
                select coalesce(sum(commission), 0) from commission_voucher
                 where tenant_id = ? and status = 'POSTED' and payee_type = ?
                   and (lower(payee_name) = lower(?) or salesman_id = ? or agent_id = ?)
                   and voucher_date >= ?""", BigDecimal.class, tenantId, in.payeeType(), name, salesmanId, agentId,
                Date.valueOf(yearStart));
        BigDecimal rate = BigDecimal.valueOf(settings.number("reporting.commission_tds_basis_points"))
                .movePointLeft(2);
        BigDecimal tds = rate.signum() == 0 ? BigDecimal.ZERO
                : Tds.compute(before, commission,
                        BigDecimal.valueOf(settings.number("reporting.commission_tds_threshold")), rate).tds();
        Integer number = jdbc.queryForObject(
                "select coalesce(max(doc_no), 0) + 1 from commission_voucher where tenant_id = ?", Integer.class,
                tenantId);
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                insert into commission_voucher (id, tenant_id, doc_no, payee_type, salesman_id, agent_id, payee_name,
                    voucher_date, from_date, to_date, base_amount, percent, commission, tds_percent, tds_amount,
                    created_at, created_by, updated_at, updated_by, side)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                in.id(), tenantId, number, in.payeeType(), salesmanId, agentId, name,
                Date.valueOf(date), Date.valueOf(in.from()), Date.valueOf(in.to()), base, percent, commission,
                tds.signum() == 0 ? BigDecimal.ZERO : rate, tds, now, by, now, by, side);
        List<VoucherStore.Entry> entries = new ArrayList<>();
        entries.add(entry(tenantId, purchase ? "COMMISSION_PURCHASE" : "COMMISSION_EXPENSE", "DR", commission,
                by));
        entries.add(entry(tenantId, "COMMISSION_PAYABLE", "CR", commission.subtract(tds), by));
        if (tds.signum() > 0) {
            entries.add(entry(tenantId, "TDS_PAYABLE", "CR", tds, by));
        }
        vouchers.insert(tenantId, null, SOURCE, date, SOURCE, in.id(), "Commission " + number + " to " + name,
                entries, by, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMMISSION_VOUCHER, in.id().toString(),
                "Posted commission voucher " + number));
        return find(tenantId, in.id());
    }

    private static BigDecimal percentOf(BigDecimal base, BigDecimal percent) {
        return base == null || percent == null ? null : base.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** The one percent used, else (customers on different percents) what the commission is of the base. */
    private static BigDecimal appliedPercent(CommissionFigures.Line line) {
        var used = line.customers().stream().filter(c -> c.netSales().signum() != 0 && c.percent() != null)
                .map(c -> c.percent().setScale(2, RoundingMode.HALF_UP)).distinct().toList();
        boolean allHaveOne = line.customers().stream().allMatch(c -> c.netSales().signum() == 0 || c.percent() != null);
        if (used.size() == 1 && allHaveOne) {
            return used.get(0);
        }
        return line.netSales().signum() == 0 ? BigDecimal.ZERO
                : line.commission().multiply(HUNDRED).divide(line.netSales(), 2, RoundingMode.HALF_UP);
    }

    @Transactional
    public View cancel(UUID id, String reason) {
        permissions.require(POST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", SOURCE + tenantId);
        View current = find(tenantId, id);
        if ("CANCELLED".equals(current.status())) {
            return current;
        }
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                update commission_voucher set status = 'CANCELLED', cancel_reason = ?, cancelled_at = ?,
                    updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ?""", reason.trim(), now, now, by, tenantId, id);
        var original = vouchers.find(tenantId, SOURCE, id, SOURCE).orElseThrow();
        var opposite = vouchers.entries(tenantId, original.id()).stream()
                .map(e -> new VoucherStore.Entry(e.ledgerId(), "DR".equals(e.side()) ? "CR" : "DR", e.amount()))
                .toList();
        vouchers.insert(tenantId, null, SOURCE + "_REVERSAL", LocalDate.now(clock.withZone(INDIA)), SOURCE, id,
                "Reversal of commission " + current.number(), opposite, by, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMMISSION_VOUCHER, id.toString(),
                "Cancelled commission voucher " + current.number()));
        return find(tenantId, id);
    }

    private VoucherStore.Entry entry(UUID tenantId, String code, String side, BigDecimal amount, UUID by) {
        return new VoucherStore.Entry(vouchers.systemLedger(tenantId, code, by, clock.instant()), side, amount);
    }

    private View find(UUID tenantId, UUID id) {
        return jdbc.query("select * from commission_voucher where tenant_id = ? and id = ?", ROW, tenantId, id)
                .stream().findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                        "ACCOUNTING_COMMISSION_NOT_FOUND", "We couldn’t find that voucher."));
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_COMMISSION_INVALID", message);
    }
}
