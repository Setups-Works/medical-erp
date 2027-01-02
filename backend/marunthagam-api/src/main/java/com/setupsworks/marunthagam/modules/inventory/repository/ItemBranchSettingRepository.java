package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.ItemBranchSetting;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemBranchSettingRepository extends JpaRepository<ItemBranchSetting, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ItemBranchSetting s where s.tenantId = :tenantId and s.branchId = :branchId and s.itemId = :itemId")
    Optional<ItemBranchSetting> findForUpdate(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("itemId") UUID itemId);

    /** One save of a medicine's level at a branch at a time, until the transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);
}
