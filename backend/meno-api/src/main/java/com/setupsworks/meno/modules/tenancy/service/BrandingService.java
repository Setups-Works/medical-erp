package com.setupsworks.meno.modules.tenancy.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.notification.api.OutboundPolicy;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** A chain's logo, accent colour, custom domain and message footers (ADM-20). */
@Service
public class BrandingService implements OutboundPolicy {

    public static final String MANAGE = "tenancy.branding.manage";
    private static final int MAX_LOGO_BYTES = 200 * 1024;
    private static final Pattern ACCENT = Pattern.compile("#[0-9a-f]{6}");
    private static final Pattern DOMAIN = Pattern.compile("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");

    @Schema(name = "Branding")
    public record Branding(String logo, String accent, String customDomain, String emailFooter, String whatsappFooter) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BrandingService(NamedParameterJdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Everyone signed in may read it: the screens show the logo. */
    @Transactional(readOnly = true)
    public Branding get() {
        return read(TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    @Override
    public String emailFooter(UUID tenantId) {
        String footer = read(tenantId).emailFooter();
        return footer == null ? "" : footer;
    }

    @Transactional
    public Branding save(Branding in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String logo = blank(in.logo());
        if (logo != null) {
            checkLogo(logo);
        }
        String accent = lower(in.accent());
        if (accent != null && !ACCENT.matcher(accent).matches()) {
            throw bad("accent", "Enter a colour as # and six digits or letters a to f.");
        }
        String domain = lower(in.customDomain());
        if (domain != null && (domain.length() > 253 || !DOMAIN.matcher(domain).matches())) {
            throw bad("customDomain", "Enter a domain like shop.example.com.");
        }
        try {
            jdbc.update("""
                    insert into tenant_branding (tenant_id, logo, accent, custom_domain, email_footer, whatsapp_footer,
                        updated_at, updated_by)
                    values (:tenantId, :logo, :accent, :domain, :email, :whatsapp, :at, :by)
                    on conflict (tenant_id) do update set logo = :logo, accent = :accent, custom_domain = :domain,
                        email_footer = :email, whatsapp_footer = :whatsapp, updated_at = :at, updated_by = :by,
                        version = tenant_branding.version + 1""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("logo", logo, java.sql.Types.VARCHAR)
                            .addValue("accent", accent, java.sql.Types.VARCHAR)
                            .addValue("domain", domain, java.sql.Types.VARCHAR)
                            .addValue("email", blank(in.emailFooter()), java.sql.Types.VARCHAR)
                            .addValue("whatsapp", blank(in.whatsappFooter()), java.sql.Types.VARCHAR)
                            .addValue("at", Timestamp.from(clock.instant()))
                            .addValue("by", TenantContext.userId().orElse(null)));
        } catch (DuplicateKeyException e) {
            throw new MenoException(HttpStatus.CONFLICT, "TENANCY_BRANDING_DOMAIN_TAKEN",
                    "That domain is already in use.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, tenantId.toString(), "Branding changed"));
        return read(tenantId);
    }

    private Branding read(UUID tenantId) {
        return jdbc.query("select * from tenant_branding where tenant_id = :tenantId",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, i) -> new Branding(rs.getString("logo"), rs.getString("accent"), rs.getString("custom_domain"),
                        rs.getString("email_footer"), rs.getString("whatsapp_footer")))
                .stream().findFirst().orElse(new Branding(null, null, null, null, null));
    }

    /** The declared type must match the file's own first bytes, so nothing but a picture is stored. */
    private static void checkLogo(String dataUrl) {
        boolean png = dataUrl.startsWith("data:image/png;base64,");
        boolean jpeg = dataUrl.startsWith("data:image/jpeg;base64,");
        if (!png && !jpeg) {
            throw bad("logo", "Use a PNG or JPEG picture.");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(dataUrl.substring(dataUrl.indexOf(',') + 1));
        } catch (IllegalArgumentException e) {
            throw bad("logo", "That picture could not be read.");
        }
        boolean real = bytes.length > 4 && (png ? bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                : (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8);
        if (!real || bytes.length > MAX_LOGO_BYTES) {
            throw bad("logo", "Use a PNG or JPEG picture of at most 200 KB.");
        }
    }

    private static MenoException bad(String field, String message) {
        MenoException e = new MenoException(HttpStatus.BAD_REQUEST, "TENANCY_BRANDING_INVALID", message);
        e.setProperty("field", field);
        return e;
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String lower(String v) {
        String t = blank(v);
        return t == null ? null : t.toLowerCase(Locale.ROOT);
    }
}
