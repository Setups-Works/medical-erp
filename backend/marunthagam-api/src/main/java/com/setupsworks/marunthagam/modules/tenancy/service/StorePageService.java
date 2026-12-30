package com.setupsworks.marunthagam.modules.tenancy.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.domain.OpeningHours;
import com.setupsworks.marunthagam.modules.tenancy.domain.OpeningHours.Spell;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * OMN-01: a public page per branch with its address, hours and contact. It sells nothing: an order is a WhatsApp message to
 * the shop, which bills it as usual. Not public until someone with tenancy.branch.manage publishes it.
 */
@Service
@EnableConfigurationProperties(StorePageProperties.class)
public class StorePageService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    /** {@code opens} and {@code closes} as HH:mm; the same time means 24 hours. */
    @Schema(name = "StoreHours")
    public record Hours(int day, String opens, String closes) {
    }

    /** {@code version} 0: never saved. */
    @Schema(name = "StorePageSettings")
    public record Settings(String slug, boolean published, String about, String whatsapp, List<Hours> hours, String url, long version) {
    }

    @Schema(name = "StorePage")
    public record Page(String businessName, String branchName, String logo, String about, String address, String phone, String email,
            String whatsapp, List<Hours> hours, boolean openNow, int today) {
    }

    private record Found(UUID tenantId, UUID branchId, Page page) {
    }

    private final JdbcTemplate jdbc;
    private final StorePageProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    StorePageService(JdbcTemplate jdbc, StorePageProperties properties, PermissionChecker permissions, AuditRecorder audit,
            Clock clock, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    @Transactional(readOnly = true)
    public Settings settings(UUID branchId) {
        permissions.require("tenancy.branch.view");
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        return read(tenantId, branchId);
    }

    private Settings read(UUID tenantId, UUID branchId) {
        List<Hours> hours = hours(tenantId, branchId).stream().map(StorePageService::text).toList();
        return jdbc.query("select slug, published, about, whatsapp, version from branch_store_page where tenant_id = ? and branch_id = ?",
                (rs, i) -> new Settings(rs.getString(1), rs.getBoolean(2), rs.getString(3), rs.getString(4), hours,
                        properties.linkBase() + rs.getString(1), rs.getLong(5)), tenantId, branchId)
                .stream().findFirst().orElse(new Settings(null, false, null, null, hours, null, 0));
    }

    @Transactional
    public Settings save(UUID branchId, Settings in, long version) {
        permissions.require("tenancy.branch.manage");
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        if (!SLUG.matcher(in.slug()).matches()) {
            throw invalid("slug", "Use small letters, numbers and single hyphens.");
        }
        List<Spell> spells = in.hours().stream().map(h -> new Spell(h.day(), LocalTime.parse(h.opens()), LocalTime.parse(h.closes()))).toList();
        if (OpeningHours.overlap(spells)) {
            throw invalid("hours", "Some opening hours run into each other.");
        }
        String about = in.about() == null || in.about().isBlank() ? null : in.about().trim();
        String whatsapp = in.whatsapp() == null || in.whatsapp().isBlank() ? null : in.whatsapp();
        Timestamp now = Timestamp.from(clock.instant());
        UUID by = TenantContext.userId().orElse(null);
        int rows;
        try {
            rows = version == 0
                    ? jdbc.update("""
                            insert into branch_store_page (branch_id, tenant_id, slug, published, about, whatsapp, created_at, created_by, updated_at, updated_by)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (branch_id) do nothing""",
                            branchId, tenantId, in.slug(), in.published(), about, whatsapp, now, by, now, by)
                    : jdbc.update("""
                            update branch_store_page set slug = ?, published = ?, about = ?, whatsapp = ?, updated_at = ?, updated_by = ?,
                                version = version + 1 where tenant_id = ? and branch_id = ? and version = ?""",
                            in.slug(), in.published(), about, whatsapp, now, by, tenantId, branchId, version);
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_STORE_ADDRESS_TAKEN", "Another shop uses this page address. Choose a different one.");
        }
        if (rows == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        jdbc.update("delete from branch_opening_hours where tenant_id = ? and branch_id = ?", tenantId, branchId);
        spells.forEach(s -> jdbc.update("insert into branch_opening_hours (tenant_id, branch_id, day, opens, closes) values (?, ?, ?, ?, ?)",
                tenantId, branchId, s.day(), s.opens(), s.closes()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BRANCH, branchId,
                in.published() ? "Saved the store page (public)" : "Saved the store page (not public)"));
        return read(tenantId, branchId);
    }

    /** What anyone with the address sees; only published pages of active firms exist for them. */
    public Page page(String slug) {
        if (slug == null || slug.length() > 60 || !SLUG.matcher(slug).matches()) {
            throw notFound();
        }
        return TenantContext.callAsSystem(() -> tx.execute(status -> {
            Found f = jdbc.query("""
                    select p.tenant_id, b.id, t.name, b.name, g.logo, p.about,
                           concat_ws(', ', b.address_line1, b.address_line2, b.city, s.name) || ' ' || b.pin, b.phone, b.email, p.whatsapp
                      from branch_store_page p join branch b on b.id = p.branch_id and b.tenant_id = p.tenant_id
                      join company c on c.id = b.company_id and c.active
                      join tenant t on t.id = p.tenant_id join state s on s.code = b.state_code
                      left join tenant_branding g on g.tenant_id = p.tenant_id
                     where p.slug = ? and p.published and b.is_active""",
                    (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            new Page(rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                                    rs.getString(9), rs.getString(10), List.of(), false, 0)),
                    slug).stream().findFirst().orElseThrow(StorePageService::notFound);
            List<Spell> spells = hours(f.tenantId(), f.branchId());
            ZonedDateTime now = ZonedDateTime.now(clock.withZone(ZONE));
            Page p = f.page();
            return new Page(p.businessName(), p.branchName(), p.logo(), p.about(), p.address(), p.phone(), p.email(), p.whatsapp(),
                    spells.stream().map(StorePageService::text).toList(), OpeningHours.openAt(spells, now), now.getDayOfWeek().getValue());
        }));
    }

    private List<Spell> hours(UUID tenantId, UUID branchId) {
        return jdbc.query("select day, opens, closes from branch_opening_hours where tenant_id = ? and branch_id = ? order by day, opens",
                (rs, i) -> new Spell(rs.getInt(1), rs.getObject(2, LocalTime.class), rs.getObject(3, LocalTime.class)), tenantId, branchId);
    }

    private static Hours text(Spell s) {
        return new Hours(s.day(), s.opens().toString(), s.closes().toString());
    }

    private void requireBranch(UUID tenantId, UUID branchId) {
        Integer found = jdbc.queryForObject("select count(*) from branch where tenant_id = ? and id = ?", Integer.class, tenantId, branchId);
        if (found == null || found == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_BRANCH_NOT_FOUND", "We couldn’t find that branch.");
        }
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_STORE_NOT_FOUND", "We couldn’t find this shop’s page.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_STORE_INVALID", message).setProperty("field", field);
    }
}
