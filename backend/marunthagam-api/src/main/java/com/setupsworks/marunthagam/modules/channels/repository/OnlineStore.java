package com.setupsworks.marunthagam.modules.channels.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Tables of V202612303400. Every statement is scoped to the current tenant; row-level security is the second net. */
@Repository
public class OnlineStore {

    public record Secret(byte[] cipher, byte[] nonce, byte[] wrappedKey, String keyId) {
    }

    public record Channel(String code, boolean enabled, UUID branchId, String shopKey, boolean rxAlways, String stockFeedUrl,
            String authHeader, Secret secret, Instant lastPushAt, String lastError, Instant rulesConfirmedAt, long version) {
    }

    public record ShopRef(UUID tenantId, String code) {
    }

    public record Listed(UUID itemId, String externalSku) {
    }

    public record Order(UUID id, UUID branchId, String channel, String externalRef, String status, Secret details, UUID fileId,
            String mediaId, UUID heldBillId, String rejectReason, Instant receivedAt, long version) {
    }

    public record Line(int lineNo, String text, UUID itemId, BigDecimal qty) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    OnlineStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource p() {
        return new MapSqlParameterSource("tenantId", TenantContext.requireTenantId());
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static Secret secret(ResultSet rs, String cipher, String nonce) throws SQLException {
        byte[] bytes = rs.getBytes(cipher);
        return bytes == null ? null : new Secret(bytes, rs.getBytes(nonce), rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"));
    }

    private static Channel channel(ResultSet rs, int i) throws SQLException {
        return new Channel(rs.getString("code"), rs.getBoolean("enabled"), rs.getObject("branch_id", UUID.class), rs.getString("shop_key"),
                rs.getBoolean("rx_always"), rs.getString("stock_feed_url"), rs.getString("auth_header"), secret(rs, "secret_cipher", "secret_nonce"),
                instant(rs, "last_push_at"), rs.getString("last_error"), instant(rs, "rules_confirmed_at"), rs.getLong("version"));
    }

    public List<Channel> channels() {
        return jdbc.query("select * from online_channel where tenant_id = :tenantId", p(), OnlineStore::channel);
    }

    public Optional<Channel> channel(String code) {
        return jdbc.query("select * from online_channel where tenant_id = :tenantId and code = :code", p().addValue("code", code),
                OnlineStore::channel).stream().findFirst();
    }

    /** Inserts when {@code c.version() < 0}, else updates that version; false when someone else changed it. */
    public boolean save(Channel c, UUID by, Instant now) {
        MapSqlParameterSource s = p().addValue("code", c.code()).addValue("enabled", c.enabled()).addValue("branch", c.branchId())
                .addValue("shopKey", c.shopKey()).addValue("rxAlways", c.rxAlways()).addValue("url", c.stockFeedUrl()).addValue("header", c.authHeader())
                .addValue("cipher", c.secret() == null ? null : c.secret().cipher()).addValue("nonce", c.secret() == null ? null : c.secret().nonce())
                .addValue("wrapped", c.secret() == null ? null : c.secret().wrappedKey()).addValue("keyId", c.secret() == null ? null : c.secret().keyId())
                .addValue("confirmedAt", c.rulesConfirmedAt() == null ? null : Timestamp.from(c.rulesConfirmedAt()))
                .addValue("by", by).addValue("now", Timestamp.from(now)).addValue("version", c.version());
        String sql = c.version() < 0
                ? """
                insert into online_channel (tenant_id, code, enabled, branch_id, shop_key, rx_always, stock_feed_url, auth_header, secret_cipher,
                    secret_nonce, wrapped_data_key, wrapping_key_id, rules_confirmed_at, rules_confirmed_by, updated_at, updated_by)
                values (:tenantId, :code, :enabled, :branch, :shopKey, :rxAlways, :url, :header, :cipher, :nonce, :wrapped, :keyId, :confirmedAt,
                    :by, :now, :by) on conflict (tenant_id, code) do nothing"""
                : """
                update online_channel set enabled = :enabled, branch_id = :branch, shop_key = :shopKey, rx_always = :rxAlways, stock_feed_url = :url,
                    auth_header = :header, secret_cipher = :cipher, secret_nonce = :nonce, wrapped_data_key = :wrapped, wrapping_key_id = :keyId,
                    rules_confirmed_at = :confirmedAt, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and code = :code and version = :version""";
        return jdbc.update(sql, s) == 1;
    }

    public void pushed(String code, String error, Instant now) {
        jdbc.update("""
                update online_channel set last_error = :error, last_push_at = case when :error::text is null then :now else last_push_at end
                 where tenant_id = :tenantId and code = :code""",
                p().addValue("code", code).addValue("error", error).addValue("now", Timestamp.from(now)));
    }

    /** Before a tenant is known: call as system. */
    public Optional<ShopRef> byShopKey(String shopKey) {
        return jdbc.query("select tenant_id, code from online_channel where shop_key = :key and enabled", new MapSqlParameterSource("key", shopKey),
                (rs, i) -> new ShopRef(rs.getObject(1, UUID.class), rs.getString(2))).stream().findFirst();
    }

    /** Channels that have a stock address: call as system. */
    public List<ShopRef> pushTargets() {
        return jdbc.query("select tenant_id, code from online_channel where enabled and stock_feed_url is not null", new MapSqlParameterSource(),
                (rs, i) -> new ShopRef(rs.getObject(1, UUID.class), rs.getString(2)));
    }

    public List<Listed> listed(String channel) {
        return jdbc.query("select item_id, external_sku from online_channel_item where tenant_id = :tenantId and channel = :channel order by external_sku",
                p().addValue("channel", channel), (rs, i) -> new Listed(rs.getObject(1, UUID.class), rs.getString(2)));
    }

    public void list(String channel, UUID itemId, String sku, UUID by, Instant now) {
        jdbc.update("""
                insert into online_channel_item (tenant_id, channel, item_id, external_sku, created_at, created_by)
                values (:tenantId, :channel, :item, :sku, :now, :by)
                on conflict (tenant_id, channel, item_id) do update set external_sku = excluded.external_sku""",
                p().addValue("channel", channel).addValue("item", itemId).addValue("sku", sku).addValue("by", by).addValue("now", Timestamp.from(now)));
    }

    public boolean unlist(String channel, UUID itemId) {
        return jdbc.update("delete from online_channel_item where tenant_id = :tenantId and channel = :channel and item_id = :item",
                p().addValue("channel", channel).addValue("item", itemId)) == 1;
    }

    private static Order order(ResultSet rs, int i) throws SQLException {
        return new Order(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("channel"), rs.getString("external_ref"),
                rs.getString("status"), secret(rs, "details_cipher", "details_nonce"), rs.getObject("prescription_file_id", UUID.class),
                rs.getString("media_id"), rs.getObject("held_bill_id", UUID.class), rs.getString("reject_reason"), instant(rs, "received_at"), rs.getLong("version"));
    }

    public Optional<Order> order(UUID id) {
        return jdbc.query("select * from online_order where tenant_id = :tenantId and id = :id", p().addValue("id", id), OnlineStore::order).stream().findFirst();
    }

    public Optional<Order> byRef(String channel, String externalRef) {
        return jdbc.query("select * from online_order where tenant_id = :tenantId and channel = :channel and external_ref = :ref",
                p().addValue("channel", channel).addValue("ref", externalRef), OnlineStore::order).stream().findFirst();
    }

    /** The order a WhatsApp number is still adding to. */
    public Optional<Order> openByPhone(String channel, String phoneHash) {
        return jdbc.query("""
                select * from online_order where tenant_id = :tenantId and channel = :channel and phone_hash = :hash and status = 'NEW'
                 order by received_at desc limit 1""", p().addValue("channel", channel).addValue("hash", phoneHash), OnlineStore::order)
                .stream().findFirst();
    }

    public List<Order> orders(String status, String channel, int page, int size) {
        return jdbc.query("select * from online_order where tenant_id = :tenantId" + filter(status, channel)
                + " order by received_at desc, id desc limit :size offset :offset",
                p().addValue("status", status).addValue("channel", channel).addValue("size", size).addValue("offset", (long) page * size), OnlineStore::order);
    }

    public long count(String status, String channel) {
        return jdbc.queryForObject("select count(*) from online_order where tenant_id = :tenantId" + filter(status, channel),
                p().addValue("status", status).addValue("channel", channel), Long.class);
    }

    private static String filter(String status, String channel) {
        return (status == null ? "" : " and status = :status") + (channel == null ? "" : " and channel = :channel");
    }

    /** False when this channel already sent this reference. */
    public boolean insert(UUID id, UUID branchId, String channel, String externalRef, Secret details, String phoneHash, UUID fileId, String mediaId, Instant now) {
        return jdbc.update("""
                insert into online_order (id, tenant_id, branch_id, channel, external_ref, details_cipher, details_nonce, wrapped_data_key,
                    wrapping_key_id, phone_hash, prescription_file_id, media_id, received_at, updated_at)
                values (:id, :tenantId, :branch, :channel, :ref, :cipher, :nonce, :wrapped, :keyId, :phone, :file, :media, :now, :now)
                on conflict (tenant_id, channel, external_ref) do nothing""",
                p().addValue("id", id).addValue("branch", branchId).addValue("channel", channel).addValue("ref", externalRef)
                        .addValue("cipher", details.cipher()).addValue("nonce", details.nonce()).addValue("wrapped", details.wrappedKey())
                        .addValue("keyId", details.keyId()).addValue("phone", phoneHash).addValue("file", fileId).addValue("media", mediaId)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    /** More from the same customer on an order nobody has taken up yet. */
    public void append(UUID id, Secret details, String mediaId, Instant now) {
        jdbc.update("""
                update online_order set details_cipher = :cipher, details_nonce = :nonce, wrapped_data_key = :wrapped, wrapping_key_id = :keyId,
                    media_id = coalesce(:media::text, media_id), prescription_file_id = case when :media::text is null then prescription_file_id end,
                    updated_at = :now, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                p().addValue("id", id).addValue("cipher", details.cipher()).addValue("nonce", details.nonce()).addValue("wrapped", details.wrappedKey())
                        .addValue("keyId", details.keyId()).addValue("media", mediaId).addValue("now", Timestamp.from(now)));
    }

    public List<Line> lines(UUID orderId) {
        return jdbc.query("select * from online_order_line where tenant_id = :tenantId and order_id = :id order by line_no", p().addValue("id", orderId),
                (rs, i) -> new Line(rs.getInt("line_no"), rs.getString("item_text"), rs.getObject("item_id", UUID.class), rs.getBigDecimal("qty")));
    }

    public void replaceLines(UUID orderId, List<Line> lines) {
        jdbc.update("delete from online_order_line where tenant_id = :tenantId and order_id = :id", p().addValue("id", orderId));
        for (Line l : lines) {
            jdbc.update("insert into online_order_line (tenant_id, order_id, line_no, item_text, item_id, qty) values (:tenantId, :id, :no, :text, :item, :qty)",
                    p().addValue("id", orderId).addValue("no", l.lineNo()).addValue("text", l.text()).addValue("item", l.itemId()).addValue("qty", l.qty()));
        }
    }

    /** False when the order is no longer at that version. */
    public boolean move(UUID id, long version, String status, UUID heldBillId, String reason, UUID by, Instant now) {
        return jdbc.update("""
                update online_order set status = :status, held_bill_id = coalesce(:held, held_bill_id), reject_reason = :reason, updated_at = :now,
                    updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                p().addValue("id", id).addValue("version", version).addValue("status", status).addValue("held", heldBillId).addValue("reason", reason)
                        .addValue("by", by).addValue("now", Timestamp.from(now))) == 1;
    }

    public void file(UUID id, UUID fileId) {
        jdbc.update("update online_order set prescription_file_id = :file where tenant_id = :tenantId and id = :id", p().addValue("id", id).addValue("file", fileId));
    }
}
