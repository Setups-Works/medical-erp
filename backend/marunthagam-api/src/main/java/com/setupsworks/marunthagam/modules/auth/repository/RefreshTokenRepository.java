package com.setupsworks.marunthagam.modules.auth.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.auth.domain.RefreshToken;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("update RefreshToken r set r.revokedAt = :now where r.familyId = :familyId and r.revokedAt is null")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

    /** The live token of each signed-in session of one person (one per family). */
    @Query("select r from RefreshToken r where r.userId = :userId and r.revokedAt is null and r.expiresAt > :now order by r.createdAt desc")
    java.util.List<RefreshToken> findLive(@Param("userId") UUID userId, @Param("now") Instant now);

    /** Those of these sessions that are neither signed out nor expired. */
    @Query("select distinct r.familyId from RefreshToken r where r.familyId in :familyIds and r.revokedAt is null and r.expiresAt > :now")
    java.util.Set<UUID> findLiveFamilies(@Param("familyIds") java.util.Collection<UUID> familyIds, @Param("now") Instant now);

    /** When the session behind a family started (its first token). */
    @Query("select min(r.createdAt) from RefreshToken r where r.familyId = :familyId")
    Instant startedAt(@Param("familyId") UUID familyId);

    /** Ends one session, only if it belongs to this person. */
    @Modifying
    @Query("update RefreshToken r set r.revokedAt = :now where r.familyId = :familyId and r.userId = :userId and r.revokedAt is null")
    int revokeFamilyOfUser(@Param("familyId") UUID familyId, @Param("userId") UUID userId, @Param("now") Instant now);

    /** Signs the user out everywhere (password reset, AUT-01). */
    @Modifying
    @Query("update RefreshToken r set r.revokedAt = :now where r.userId = :userId and r.revokedAt is null")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);
}
