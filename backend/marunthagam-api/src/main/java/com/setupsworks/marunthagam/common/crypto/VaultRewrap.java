package com.setupsworks.marunthagam.common.crypto;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The SQL half of a key rotation (PLT-36): for one table that keeps a wrapped data key and the id of the key that wrapped it, finds this business's rows under another key and re-wraps each under the active one.
 * Table and column names are the calling module's own constants (never input). The row's data key and ciphertext are not touched.
 */
public final class VaultRewrap {

    /** Re-wraps {@code wrapped} (made under {@code oldKeyId}) under the active key; the record id is what the seal was bound to. */
    @FunctionalInterface
    public interface Rewrapper {
        byte[] rewrap(UUID tenantId, UUID recordId, byte[] wrapped, String oldKeyId);
    }

    private VaultRewrap() {
    }

    private static String where(String keyCol, String wrappedCol, String extra) {
        return " from %s where tenant_id = :t and " + keyCol + " is not null and " + wrappedCol + " is not null and " + keyCol + " <> :active" + (extra == null ? "" : " and " + extra);
    }

    public static long stale(NamedParameterJdbcTemplate jdbc, UUID tenantId, String table, String keyCol, String wrappedCol, String activeKeyId) {
        return jdbc.queryForObject("select count(*)" + where(keyCol, wrappedCol, null).formatted(table), new MapSqlParameterSource("t", tenantId).addValue("active", activeKeyId), Long.class);
    }

    /** {@code idCol} is the row id; {@code aadCol} the column whose value the seal was bound to (usually the same). */
    public static long rewrap(NamedParameterJdbcTemplate jdbc, UUID tenantId, String table, String idCol, String aadCol, String keyCol, String wrappedCol, String activeKeyId, Rewrapper rewrapper) {
        record R(UUID id, UUID aad, byte[] wrapped, String keyId) {
        }
        List<R> rows = jdbc.query("select " + idCol + " as id, " + aadCol + " as aad, " + wrappedCol + " as w, " + keyCol + " as k" + where(keyCol, wrappedCol, null).formatted(table),
                new MapSqlParameterSource("t", tenantId).addValue("active", activeKeyId), (rs, n) -> new R(rs.getObject("id", UUID.class), rs.getObject("aad", UUID.class), rs.getBytes("w"), rs.getString("k")));
        long moved = 0;
        for (R r : rows) {
            byte[] fresh = rewrapper.rewrap(tenantId, r.aad(), r.wrapped(), r.keyId());
            moved += jdbc.update("update " + table + " set " + wrappedCol + " = :w, " + keyCol + " = :active where tenant_id = :t and " + idCol + " = :id and " + keyCol + " = :old",
                    new MapSqlParameterSource("w", fresh).addValue("active", activeKeyId).addValue("t", tenantId).addValue("id", r.id()).addValue("old", r.keyId()));
        }
        return moved;
    }

    /** Convenience for callers that hold a function instead of a lambda type. */
    public static Rewrapper of(Function<Object[], byte[]> f) {
        return (t, id, w, k) -> f.apply(new Object[] { t, id, w, k });
    }
}
