package com.setupsworks.marunthagam.modules.auth.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.identity.api.DirectoryUsers;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** PLT-34: SCIM 2.0 users for the business whose token is presented. Deleting or deactivating switches the person off; records stay. */
@Service
public class ScimService {

    private static final Pattern USER_NAME = Pattern.compile("^\\s*userName\\s+eq\\s+\"([^\"]{1,254})\"\\s*$", Pattern.CASE_INSENSITIVE);

    public record Person(UUID id, String userName, String displayName, boolean active, String externalId) {
    }

    public record People(List<Person> items, long total, int startIndex) {
    }

    /** What the directory sent; null means "not given". */
    public record Incoming(String userName, String displayName, Boolean active, String externalId) {
    }

    private final JdbcTemplate jdbc;
    private final DirectoryUsers users;
    private final SsoStore store;
    private final Clock clock;

    ScimService(JdbcTemplate jdbc, DirectoryUsers users, SsoStore store, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.store = store;
        this.clock = clock;
    }

    /** Runs the work as the token's business; 401 when the token is unknown or revoked. */
    public <T> T withToken(String authorization, Function<UUID, T> work) {
        String token = authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7) ? authorization.substring(7).trim() : "";
        UUID tenantId = token.isEmpty() ? null : TenantContext.callAsSystem(() -> jdbc.query("update scim_token set last_used_at = ? where token_hash = ? and revoked_at is null returning tenant_id",
                (rs, i) -> rs.getObject(1, UUID.class), Timestamp.from(clock.instant()), SsoStore.sha256(token)).stream().findFirst().orElse(null));
        if (tenantId == null) {
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "SCIM_UNAUTHORIZED", "The token isn't valid.");
        }
        return TenantContext.callAs(tenantId, null, () -> work.apply(tenantId));
    }

    public People list(String filter, int startIndex, int count) {
        String email = null;
        if (filter != null && !filter.isBlank()) {
            Matcher m = USER_NAME.matcher(filter);
            if (!m.matches()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SCIM_FILTER_UNSUPPORTED", "Only userName eq \"…\" is supported.");
            }
            email = m.group(1);
        }
        int start = Math.max(1, startIndex);
        var page = users.list(email, start - 1, Math.max(0, Math.min(count, 200)));
        return new People(page.items().stream().map(this::person).toList(), page.total(), start);
    }

    public Person get(UUID id) {
        return person(users.find(id).orElseThrow(ScimService::unknown));
    }

    public Person create(UUID tenantId, Incoming in) {
        SsoStore.Config c = store.byTenant(tenantId).orElseThrow(ScimService::notReady);
        if (c.defaultRole() == null || c.allowedDomains().isEmpty()) {
            throw notReady();
        }
        String email = in.userName() == null ? "" : in.userName().trim().toLowerCase(Locale.ROOT);
        String domain = email.substring(email.lastIndexOf('@') + 1);
        if (Arrays.stream(c.allowedDomains().split(",")).noneMatch(domain::equals)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SCIM_DOMAIN_NOT_ALLOWED", "That email domain isn't one of the business's.");
        }
        if (users.emailOwner(email).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SSO_EMAIL_TAKEN", "Someone already uses that email.");
        }
        var created = users.create(email, in.displayName(), c.defaultRole());
        link(tenantId, created.id(), in.externalId());
        if (Boolean.FALSE.equals(in.active())) {
            users.setActive(created.id(), false);
        }
        return get(created.id());
    }

    public Person update(UUID tenantId, UUID id, Incoming in) {
        var current = users.find(id).orElseThrow(ScimService::unknown);
        if (in.userName() != null && !in.userName().trim().equalsIgnoreCase(current.email())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SCIM_USERNAME_FIXED", "The email can't be changed here. Switch the person off and add them again.");
        }
        if (in.displayName() != null && !in.displayName().isBlank() && !in.displayName().trim().equals(current.fullName())) {
            users.rename(id, in.displayName());
        }
        if (in.active() != null) {
            users.setActive(id, in.active());
        }
        link(tenantId, id, in.externalId());
        return get(id);
    }

    public void delete(UUID id) {
        users.find(id).orElseThrow(ScimService::unknown);
        users.setActive(id, false);
    }

    private void link(UUID tenantId, UUID userId, String externalId) {
        if (externalId != null && !externalId.isBlank() && externalId.length() <= 200) {
            jdbc.update("insert into scim_link (tenant_id, user_id, external_id) values (?, ?, ?) on conflict (tenant_id, user_id) do update set external_id = excluded.external_id",
                    tenantId, userId, externalId);
        }
    }

    private Person person(DirectoryUsers.DirectoryUser u) {
        String external = jdbc.query("select external_id from scim_link where tenant_id = ? and user_id = ?", (rs, i) -> rs.getString(1), TenantContext.requireTenantId(), u.id())
                .stream().findFirst().orElse(null);
        return new Person(u.id(), u.email(), u.fullName(), u.active(), external);
    }

    private static MarunthagamException notReady() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SCIM_NOT_READY", "Set a default role and the business's email domains under Single sign-on first.");
    }

    private static MarunthagamException unknown() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SSO_USER_NOT_FOUND", "We couldn't find that person.");
    }
}
