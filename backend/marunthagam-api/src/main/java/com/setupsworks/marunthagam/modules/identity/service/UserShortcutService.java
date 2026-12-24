package com.setupsworks.marunthagam.modules.identity.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The signed-in person's own shortcut keys (MKT-08). Nothing here is shared or audited: it is a personal preference,
 * and the server only checks the shape. Whether a key clashes with another shortcut is checked on the screen, where the
 * whole list is; the server refuses the same key twice for one person.
 */
@Service
public class UserShortcutService {

    private static final Pattern ID = Pattern.compile("^[a-z]+\\.[a-z0-9-]{1,70}$");
    private static final Pattern KEYS = Pattern.compile(
            "^(F([1-9]|1[0-2])|((Ctrl|Alt)\\+){1,2}(Shift\\+)?([A-Z0-9]|F([1-9]|1[0-2])|Esc|Del|Enter|Tab|Space|←|↑|→|↓|[-=,./;'\\[\\]\\\\]))$");

    private final NamedParameterJdbcTemplate jdbc;
    private final ShortcutProperties properties;
    private final Clock clock;

    UserShortcutService(NamedParameterJdbcTemplate jdbc, ShortcutProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    public record UserShortcut(String shortcutId, String keys) {
    }

    public record UserShortcuts(List<UserShortcut> items) {
    }

    @Transactional(readOnly = true)
    public UserShortcuts list() {
        return new UserShortcuts(jdbc.query("""
                select shortcut_id, keys from user_shortcut where tenant_id = :tenantId and user_id = :userId
                 order by shortcut_id""", scope(), (rs, n) -> new UserShortcut(rs.getString(1), rs.getString(2))));
    }

    @Transactional
    public UserShortcut set(String shortcutId, String keys) {
        if (shortcutId == null || !ID.matcher(shortcutId).matches()) {
            throw bad("IDENTITY_SHORTCUT_ID_INVALID", "That isn't a shortcut.");
        }
        if (keys == null || !KEYS.matcher(keys.trim()).matches()) {
            throw bad("IDENTITY_SHORTCUT_KEYS_INVALID",
                    "Use a function key, or Ctrl or Alt with a key, for example Ctrl+Alt+B.");
        }
        Integer count = jdbc.queryForObject("select count(*) from user_shortcut where tenant_id = :tenantId "
                + "and user_id = :userId and shortcut_id <> :id", scope().addValue("id", shortcutId), Integer.class);
        if (count != null && count >= properties.maxPerUser()) {
            throw bad("IDENTITY_SHORTCUT_TOO_MANY", "You have changed as many shortcuts as is allowed.");
        }
        Timestamp now = Timestamp.from(clock.instant());
        try {
            jdbc.update("""
                    insert into user_shortcut (tenant_id, user_id, shortcut_id, keys, created_at, updated_at)
                    values (:tenantId, :userId, :id, :keys, :now, :now)
                    on conflict (tenant_id, user_id, shortcut_id) do update
                       set keys = excluded.keys, updated_at = excluded.updated_at, version = user_shortcut.version + 1""",
                    scope().addValue("id", shortcutId).addValue("keys", keys.trim()).addValue("now", now));
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IDENTITY_SHORTCUT_KEYS_TAKEN",
                    "You already use these keys for another shortcut.");
        }
        return new UserShortcut(shortcutId, keys.trim());
    }

    /** Back to the product default for one action; nothing to do when it was never changed. */
    @Transactional
    public void reset(String shortcutId) {
        jdbc.update("delete from user_shortcut where tenant_id = :tenantId and user_id = :userId and shortcut_id = :id",
                scope().addValue("id", shortcutId));
    }

    @Transactional
    public void resetAll() {
        jdbc.update("delete from user_shortcut where tenant_id = :tenantId and user_id = :userId", scope());
    }

    private static MapSqlParameterSource scope() {
        UUID userId = TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in."));
        return new MapSqlParameterSource("tenantId", TenantContext.requireTenantId()).addValue("userId", userId);
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
