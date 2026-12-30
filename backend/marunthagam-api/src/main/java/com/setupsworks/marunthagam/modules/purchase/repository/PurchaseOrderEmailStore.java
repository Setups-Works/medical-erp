package com.setupsworks.marunthagam.modules.purchase.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The emails sent for purchase orders: insert only. */
@Repository
public class PurchaseOrderEmailStore {

    public record OrderEmail(String sentTo, String status, Instant sentAt, String sentByName) {
    }

    private final JdbcTemplate jdbc;

    PurchaseOrderEmailStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID tenantId, UUID orderId, String to, String status, Instant at, UUID by) {
        jdbc.update("""
                insert into purchase_order_email (id, tenant_id, order_id, sent_to, status, sent_at, sent_by)
                values (?, ?, ?, ?, ?, ?, ?)""", Uuids.v7(), tenantId, orderId, to, status, Timestamp.from(at), by);
    }

    /** Newest first. */
    public List<OrderEmail> of(UUID tenantId, UUID orderId, int limit) {
        return jdbc.query("""
                select e.sent_to, e.status, e.sent_at, u.full_name from purchase_order_email e
                  left join app_user u on u.id = e.sent_by and u.tenant_id = e.tenant_id
                 where e.tenant_id = ? and e.order_id = ? order by e.sent_at desc, e.id desc limit ?""",
                (rs, n) -> new OrderEmail(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getString(4)),
                tenantId, orderId, limit);
    }
}
