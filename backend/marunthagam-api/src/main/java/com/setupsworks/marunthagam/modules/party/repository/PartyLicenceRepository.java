package com.setupsworks.marunthagam.modules.party.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Licences of parties, and the expiry reminders already sent (PTY-19). Every query names the tenant. */
public interface PartyLicenceRepository extends JpaRepository<PartyLicence, UUID>,
        JpaSpecificationExecutor<PartyLicence> {

    @Query("""
            select l from PartyLicence l join fetch l.party
             where l.tenantId = :tenantId and l.party.id = :partyId and l.id = :id""")
    Optional<PartyLicence> findOne(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId,
            @Param("id") UUID id);

    @Query("""
            select l from PartyLicence l where l.tenantId = :tenantId and l.party.id = :partyId
             order by l.kind, l.validTo, l.id""")
    List<PartyLicence> findOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    @Query("select count(l) from PartyLicence l where l.tenantId = :tenantId and l.party.id = :partyId")
    long countOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    /** Licences of active parties that run out between {@code today} and {@code until}. */
    @Query("""
            select l from PartyLicence l join fetch l.party p
             where l.tenantId = :tenantId and p.active = true and l.validTo between :today and :until
             order by l.validTo, l.id""")
    List<PartyLicence> findExpiring(@Param("tenantId") UUID tenantId, @Param("today") LocalDate today,
            @Param("until") LocalDate until);

    /**
     * Moves a merged party's licences to the survivor, except one the survivor already holds (same kind, form and
     * number). Reminders follow the licence id, so they continue.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update party_licence l set party_id = :keepId
             where l.tenant_id = :tenantId and l.party_id = :mergedId
               and not exists (select 1 from party_licence k where k.tenant_id = l.tenant_id
                    and k.party_id = :keepId and k.kind = l.kind and coalesce(k.form, '') = coalesce(l.form, '')
                    and lower(btrim(k.number)) = lower(btrim(l.number)))""", nativeQuery = true)
    int moveToSurvivor(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId,
            @Param("mergedId") UUID mergedId);

    /** Every active business; read as the system (RLS bypassed) by the nightly job only. */
    @Query(value = "select id from tenant where status = 'ACTIVE' order by id", nativeQuery = true)
    List<UUID> activeTenantIds();

    /** 1 the first time; 0 when this reminder of this expiry date was sent before. */
    @Modifying
    @Query(value = """
            insert into party_licence_reminder (tenant_id, licence_id, valid_to, days_before, sent_at)
            values (:tenantId, :licenceId, :validTo, :daysBefore, :now) on conflict do nothing""", nativeQuery = true)
    int claimReminder(@Param("tenantId") UUID tenantId, @Param("licenceId") UUID licenceId,
            @Param("validTo") LocalDate validTo, @Param("daysBefore") int daysBefore, @Param("now") Instant now);
}
