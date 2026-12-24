package com.setupsworks.marunthagam.modules.identity.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.DirectoryUsers;
import com.setupsworks.marunthagam.modules.identity.api.LoginAccount;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class DirectoryUsersService implements DirectoryUsers {

    private static final String BREAK_GLASS = "security.sso.breakglass";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppUserRepository users;
    private final PasswordEncoder passwords;
    private final JdbcTemplate jdbc;
    private final AuditRecorder audit;
    private final EntitlementGuard entitlements;
    private final Clock clock;

    DirectoryUsersService(AppUserRepository users, PasswordEncoder passwords, JdbcTemplate jdbc, AuditRecorder audit, EntitlementGuard entitlements, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.jdbc = jdbc;
        this.audit = audit;
        this.entitlements = entitlements;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public Optional<UUID> emailOwner(String email) {
        return TenantContext.callAsSystem(() -> jdbc.query("select tenant_id from app_user where email = ?", (rs, i) -> rs.getObject(1, UUID.class), lower(email))
                .stream().findFirst());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LoginAccount> signInAccount(String email) {
        UUID tenantId = TenantContext.requireTenantId();
        return jdbc.query("select u.id, u.email, u.full_name from app_user u where u.tenant_id = ? and u.email = ? and u.status = 'ACTIVE'",
                (rs, i) -> new LoginAccount(rs.getObject(1, UUID.class), tenantId, rs.getString(2), rs.getString(3),
                        Set.copyOf(jdbc.queryForList("select role from user_role where user_id = ?", String.class, rs.getObject(1, UUID.class)))),
                tenantId, lower(email)).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DirectoryUser> find(UUID userId) {
        return jdbc.query("select id, email, full_name, status from app_user where tenant_id = ? and id = ?", (rs, i) -> map(rs), TenantContext.requireTenantId(), userId)
                .stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Page list(String email, int offset, int limit) {
        UUID tenantId = TenantContext.requireTenantId();
        String filter = email == null ? null : lower(email);
        long total = jdbc.queryForObject("select count(*) from app_user where tenant_id = ? and (cast(? as text) is null or email = ?)", Long.class, tenantId, filter, filter);
        List<DirectoryUser> items = jdbc.query("select id, email, full_name, status from app_user where tenant_id = ? and (cast(? as text) is null or email = ?) order by created_at, id offset ? limit ?",
                (rs, i) -> map(rs), tenantId, filter, filter, offset, limit);
        return new Page(items, total);
    }

    @Override
    public DirectoryUser create(String email, String fullName, String role) {
        UUID tenantId = TenantContext.requireTenantId();
        String address = lower(email);
        if (address.length() > 254 || !address.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SSO_EMAIL_INVALID", "That isn't an email address.");
        }
        if (!roleAllowed(role)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SSO_ROLE_NOT_ALLOWED", "Choose a role that can be given to staff.");
        }
        // The unique index on email is the final guard; this gives the friendly answer.
        if (jdbc.queryForObject("select count(*) from app_user where tenant_id = ? and email = ?", Long.class, tenantId, address) > 0) {
            throw taken();
        }
        entitlements.requireRoomForOneMore(EntitlementGuard.Capacity.USERS, users.countByTenantIdAndStatus(tenantId, AppUser.Status.ACTIVE));
        byte[] random = new byte[48];
        RANDOM.nextBytes(random);
        String name = name(fullName, address);
        AppUser user;
        try {
            user = users.saveAndFlush(new AppUser(tenantId, address, passwords.encode(Base64.getEncoder().encodeToString(random).substring(0, 60)), name, Set.of(role), clock.instant()));
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw taken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.USER, user.getId(), name + " was added by the identity provider"));
        return find(user.getId()).orElseThrow();
    }

    @Override
    public DirectoryUser rename(UUID userId, String fullName) {
        DirectoryUser before = find(userId).orElseThrow(DirectoryUsersService::unknown);
        String name = name(fullName, before.email());
        jdbc.update("update app_user set full_name = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ?",
                name, java.sql.Timestamp.from(clock.instant()), TenantContext.requireTenantId(), userId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.USER, userId, "Name set to " + name + " by the identity provider"));
        return find(userId).orElseThrow();
    }

    @Override
    public DirectoryUser setActive(UUID userId, boolean active) {
        UUID tenantId = TenantContext.requireTenantId();
        DirectoryUser before = find(userId).orElseThrow(DirectoryUsersService::unknown);
        if (before.active() == active) {
            return before;
        }
        if (!active && mayBreakGlass(jdbc.queryForList("select role from user_role where user_id = ?", String.class, userId))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SSO_OWNER_PROTECTED", "The business owner can't be switched off from a directory.");
        }
        if (active) {
            entitlements.requireRoomForOneMore(EntitlementGuard.Capacity.USERS, users.countByTenantIdAndStatus(tenantId, AppUser.Status.ACTIVE));
        }
        jdbc.update("update app_user set status = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ?",
                active ? "ACTIVE" : "DISABLED", java.sql.Timestamp.from(clock.instant()), tenantId, userId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.USER, userId, (active ? "Switched on" : "Switched off") + " by the identity provider"));
        return find(userId).orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean roleAllowed(String role) {
        return role != null && jdbc.queryForObject("""
                select count(*) from role r where r.code = ? and r.invitable
                   and not exists (select 1 from role_permission p where p.role = r.code and p.permission_code = ?)""", Long.class, role, BREAK_GLASS) > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayBreakGlass(Collection<String> roles) {
        return jdbc.queryForObject("select count(*) from role_permission where permission_code = ? and role = any(string_to_array(?, ','))", Long.class,
                BREAK_GLASS, String.join(",", roles)) > 0;
    }

    private static DirectoryUser map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new DirectoryUser(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), "ACTIVE".equals(rs.getString(4)));
    }

    private static String lower(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String name(String fullName, String email) {
        String name = fullName == null || fullName.isBlank() ? email.substring(0, email.indexOf('@')) : fullName.trim();
        return name.length() > 200 ? name.substring(0, 200) : name;
    }

    private static MarunthagamException taken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SSO_EMAIL_TAKEN", "Someone already uses that email.");
    }

    private static MarunthagamException unknown() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SSO_USER_NOT_FOUND", "We couldn't find that person.");
    }
}
