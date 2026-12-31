package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Category;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Categories and therapeutic classes (CAT-06). Every query names the tenant; row-level security is the safety net. */
public interface CategoryRepository extends JpaRepository<Category, UUID> {

    Optional<Category> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.tenantId = :tenantId and c.id = :id")
    Optional<Category> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Both kinds, top level first and children under their parent, each by name. */
    @Query("""
            select c from Category c left join fetch c.parent p
             where c.tenantId = :tenantId
             order by c.kind, lower(coalesce(p.name, c.name)), case when p.id is null then 0 else 1 end, lower(c.name), c.id""")
    List<Category> findTree(@Param("tenantId") UUID tenantId);

    /** Groups of this kind with this name at either level (ignoring case), an active and top-level one first. */
    @Query("""
            select c from Category c left join c.parent p
             where c.tenantId = :tenantId and c.kind = :kind and lower(c.name) = lower(:name)
             order by c.active desc, case when p.id is null then 0 else 1 end, c.id""")
    List<Category> findByName(@Param("tenantId") UUID tenantId, @Param("kind") String kind, @Param("name") String name);

    /** The active group written like this (ignoring case): its name, or "Parent > Name" for one under another. */
    @Query("""
            select c from Category c left join fetch c.parent p
             where c.tenantId = :tenantId and c.kind = :kind and c.active = true
               and lower(case when p.id is null then c.name else concat(p.name, ' > ', c.name) end) = lower(:path)
             order by c.id""")
    List<Category> findActiveByPath(@Param("tenantId") UUID tenantId, @Param("kind") String kind,
            @Param("path") String path);

    /** {@code exceptId}: the group being changed, or a random id when adding. */
    @Query("""
            select count(c) > 0 from Category c
             where c.tenantId = :tenantId and c.kind = :kind and c.parent is null and lower(c.name) = lower(:name)
               and c.id <> :exceptId""")
    boolean topNameTaken(@Param("tenantId") UUID tenantId, @Param("kind") String kind, @Param("name") String name,
            @Param("exceptId") UUID exceptId);

    @Query("""
            select count(c) > 0 from Category c
             where c.tenantId = :tenantId and c.parent.id = :parentId and lower(c.name) = lower(:name)
               and c.id <> :exceptId""")
    boolean nameTakenUnder(@Param("tenantId") UUID tenantId, @Param("parentId") UUID parentId,
            @Param("name") String name, @Param("exceptId") UUID exceptId);

    @Query("select count(c) > 0 from Category c where c.tenantId = :tenantId and c.parent.id = :id and c.active = true")
    boolean hasActiveChildren(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
