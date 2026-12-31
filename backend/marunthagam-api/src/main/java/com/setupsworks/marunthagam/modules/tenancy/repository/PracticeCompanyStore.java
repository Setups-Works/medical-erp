package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder.Item;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder.Party;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Practice companies (AUT-12): the link to the business that is practising, and the sample lists they start with. */
@Repository
public class PracticeCompanyStore {

    private final JdbcTemplate jdbc;

    PracticeCompanyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isPractice(UUID tenantId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from tenant_sandbox where tenant_id = ?)",
                Boolean.class, tenantId));
    }

    /** The business a tour company belongs to; empty for every other business. */
    public Optional<UUID> sourceOf(UUID tenantId) {
        return jdbc.queryForList("select source_tenant_id from tenant_sandbox where tenant_id = ? and kind = 'TOUR'",
                UUID.class, tenantId).stream().findFirst();
    }

    public void link(UUID tenantId, UUID source, String email, UUID by, Instant now) {
        jdbc.update("""
                insert into tenant_sandbox (tenant_id, source_tenant_id, owner_email, created_at, created_by, kind)
                values (?, ?, ?, ?, ?, 'TOUR')""", tenantId, source, email, Timestamp.from(now), by);
    }

    /** Closes a practice company: nobody can sign in to it or change it any more (TenantStatusGate). */
    public void close(UUID tenantId, UUID by, Instant now) {
        jdbc.update("""
                update tenant set status = 'SUSPENDED', suspended_at = ?, suspension_reason = 'Practice ended',
                       updated_at = ?, updated_by = ?, version = version + 1
                 where id = ? and status <> 'SUSPENDED'
                   and exists (select 1 from tenant_sandbox s where s.tenant_id = tenant.id and s.kind = 'TOUR')""",
                Timestamp.from(now), Timestamp.from(now), by, tenantId);
    }

    /** One series per document type, starting at 1; the prefix says practice (a long type code gets its position). */
    public void insertSeries(UUID tenantId, UUID branchId, UUID fyId, UUID by, Instant now) {
        List<String> types = jdbc.queryForList(
                "select code from lookup_option where list_code = 'document_type' order by sort_order, code", String.class);
        int n = 0;
        for (String type : types) {
            n++;
            String prefix = type.length() <= 4 ? "P" + type : "P" + n;
            jdbc.update("""
                    insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value,
                                               is_active, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, 4, 1, true, ?, ?, ?, ?)""", Uuids.v7(), tenantId, branchId, type, fyId,
                    prefix, Timestamp.from(now), by, Timestamp.from(now), by);
        }
    }

    public List<Item> sampleItems(LocalDate today) {
        return jdbc.query("""
                select code, name, composition, manufacturer, hsn_code, gst_rate, pack_type, pack_quantity, pack_label,
                       barcode, mrp, purchase_rate, batch_no, expiry_months, opening_qty
                  from practice_sample_item order by sort_order""", (rs, i) -> new Item(Uuids.v7(), rs.getString(1),
                rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getString(7),
                rs.getBigDecimal(8), rs.getString(9), rs.getString(10), rs.getBigDecimal(11), rs.getBigDecimal(12),
                rs.getString(13), endOfMonth(today.plusMonths(rs.getInt(14))), rs.getBigDecimal(15)));
    }

    public List<Party> sampleParties() {
        return jdbc.query("select code, party_type, name, credit_days from practice_sample_party order by code",
                (rs, i) -> new Party(Uuids.v7(), rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getObject(4, Integer.class)));
    }

    /** Packs show month and year only, so a medicine expires on the last day of its month. */
    private static LocalDate endOfMonth(LocalDate d) {
        return d.withDayOfMonth(d.lengthOfMonth());
    }
}
