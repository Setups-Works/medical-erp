package com.setupsworks.marunthagam.modules.compliance.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The official banned list (ref_banned_drug, loaded by staff) against this business's medicines, by salts:
 * drug_salt_key() drops strengths, brackets and order. A pair is open until the medicine is blocked, the pharmacist
 * lifted an entry of that notice, or the pair was dismissed.
 */
@Repository
public class OfficialBannedStore {

    public record ListState(boolean loaded, LocalDate sourceDate, int notices) {
    }

    public record BannedDrugMatch(UUID noticeId, String title, String noticeComposition, String referenceNo, LocalDate notifiedOn,
            UUID itemId, String itemName, String itemComposition) {
    }

    private static final String OPEN = """
              from ref_banned_drug n
              join item i on i.tenant_id = :tenantId and i.composition is not null
                         and drug_salt_key(i.composition) = n.salt_key
             where not exists (select 1 from compliance_banned_drug b
                                where b.tenant_id = :tenantId and b.item_id = i.id
                                  and ((b.status = 'ACTIVE' and b.batch_no is null)
                                    or lower(b.reference_no) = lower(n.reference_no)))
               and not exists (select 1 from compliance_banned_match_dismissal d
                                where d.tenant_id = :tenantId and d.notice_id = n.id and d.item_id = i.id)""";

    private final NamedParameterJdbcTemplate jdbc;

    OfficialBannedStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ListState state() {
        return jdbc.query("select loaded_at is not null, source_date, row_count from reference_dataset where code = 'BANNED_DRUG'",
                (rs, n) -> new ListState(rs.getBoolean(1), rs.getObject(2, LocalDate.class), rs.getInt(3)))
                .stream().findFirst().orElse(new ListState(false, null, 0));
    }

    public long countOpen(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) " + OPEN, new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    public List<BannedDrugMatch> open(UUID tenantId, int limit) {
        return jdbc.query("""
                select n.id, n.title, n.composition, n.reference_no, n.notified_on, i.id, i.name, i.composition
                """ + OPEN + " order by n.notified_on desc, i.name, i.id, n.id limit :limit",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit),
                (rs, r) -> new BannedDrugMatch(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, LocalDate.class), rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8)));
    }

    /** False when this pair is not an open match of this business (also another business's medicine). */
    public boolean dismiss(UUID tenantId, UUID noticeId, UUID itemId, String note, UUID userId, Instant now) {
        return jdbc.update("""
                insert into compliance_banned_match_dismissal (tenant_id, notice_id, item_id, note, created_at, created_by)
                select :tenantId, n.id, i.id, :note, :now, :userId
                """ + OPEN + " and n.id = :noticeId and i.id = :itemId on conflict do nothing",
                new MapSqlParameterSource("tenantId", tenantId).addValue("noticeId", noticeId)
                        .addValue("itemId", itemId).addValue("note", note).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId)) > 0;
    }
}
