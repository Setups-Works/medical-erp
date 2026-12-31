package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The official banned list (ref_banned_drug, loaded by staff) against this business's medicines, by salts:
 * drug_salt_key() drops strengths, brackets and order. A pair is open until the medicine is blocked, the pharmacist
 * lifted an entry of that notice, or the pair was dismissed.
 */
public interface OfficialBannedRepository extends Repository<BannedDrug, UUID> {

    interface ListState {
        boolean getLoaded();

        LocalDate getSourceDate();

        int getNotices();
    }

    interface Match {
        UUID getNoticeId();

        String getTitle();

        String getNoticeComposition();

        String getReferenceNo();

        LocalDate getNotifiedOn();

        UUID getItemId();

        String getItemName();

        String getItemComposition();
    }

    String OPEN = """
              from ref_banned_drug n
              join item i on i.tenant_id = :tenantId and i.composition is not null
                         and drug_salt_key(i.composition) = n.salt_key
             where not exists (select 1 from compliance_banned_drug b
                                where b.tenant_id = :tenantId and b.item_id = i.id
                                  and ((b.status = 'ACTIVE' and b.batch_no is null)
                                    or lower(b.reference_no) = lower(n.reference_no)))
               and not exists (select 1 from compliance_banned_match_dismissal d
                                where d.tenant_id = :tenantId and d.notice_id = n.id and d.item_id = i.id)""";

    @Query(nativeQuery = true, value = """
            select loaded_at is not null as loaded, source_date as sourceDate, row_count as notices
              from reference_dataset where code = 'BANNED_DRUG'""")
    Optional<ListState> state();

    @Query(nativeQuery = true, value = "select count(*) " + OPEN)
    long countOpen(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select n.id as noticeId, n.title as title, n.composition as noticeComposition, n.reference_no as referenceNo,
                   n.notified_on as notifiedOn, i.id as itemId, i.name as itemName, i.composition as itemComposition
            """ + OPEN + " order by n.notified_on desc, i.name, i.id, n.id limit :limit")
    List<Match> open(@Param("tenantId") UUID tenantId, @Param("limit") int limit);

    /** 0 when this pair is not an open match of this business (also another business's medicine). */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into compliance_banned_match_dismissal (tenant_id, notice_id, item_id, note, created_at, created_by)
            select cast(:tenantId as uuid), n.id, i.id, cast(:note as varchar), cast(:now as timestamptz),
                   cast(:userId as uuid)
            """ + OPEN + " and n.id = :noticeId and i.id = :itemId on conflict do nothing")
    int dismiss(@Param("tenantId") UUID tenantId, @Param("noticeId") UUID noticeId, @Param("itemId") UUID itemId,
            @Param("note") String note, @Param("userId") UUID userId, @Param("now") Instant now);
}
