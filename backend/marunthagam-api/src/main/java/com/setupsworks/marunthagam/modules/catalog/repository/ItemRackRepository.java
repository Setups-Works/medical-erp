package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemRack;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Which rack each medicine is kept on (CAT-07). A medicine merged into another is not counted or listed. */
public interface ItemRackRepository extends JpaRepository<ItemRack, ItemRack.Key> {

    /** How many medicines a rack holds. */
    interface Held {
        UUID getRackId();

        long getTotal();
    }

    /** Medicines on each rack; an empty rack is left out. */
    @Query("""
            select k.rackId as rackId, count(i.id) as total from ItemRack k, Item i
             where k.tenantId = :tenantId and k.rackId in :rackIds
               and i.id = k.itemId and i.tenantId = k.tenantId and i.mergedIntoId is null
             group by k.rackId""")
    List<Held> countByRack(@Param("tenantId") UUID tenantId, @Param("rackIds") Collection<UUID> rackIds);

    /** The medicines on a rack, by name. */
    @Query(value = """
            select i from Item i, ItemRack k
             where k.tenantId = :tenantId and k.rackId = :rackId
               and i.id = k.itemId and i.tenantId = k.tenantId and i.mergedIntoId is null
             order by lower(i.name), i.id""",
            countQuery = """
            select count(i.id) from Item i, ItemRack k
             where k.tenantId = :tenantId and k.rackId = :rackId
               and i.id = k.itemId and i.tenantId = k.tenantId and i.mergedIntoId is null""")
    Page<Item> findItems(@Param("tenantId") UUID tenantId, @Param("rackId") UUID rackId, Pageable page);

    /** How many of these can be kept somewhere: the business's own medicines, active and not merged away. */
    @Query("""
            select count(i.id) from Item i
             where i.tenantId = :tenantId and i.id in :itemIds and i.active = true and i.mergedIntoId is null""")
    long countPlaceable(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds);

    /** Where these medicines are now, locked in one order so two people moving the same ones can't deadlock. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select k from ItemRack k
             where k.tenantId = :tenantId and k.branchId = :branchId and k.itemId in :itemIds
             order by k.itemId""")
    List<ItemRack> findForUpdate(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("itemIds") Collection<UUID> itemIds);

    @Modifying
    @Query("delete from ItemRack k where k.tenantId = :tenantId and k.rackId = :rackId and k.itemId = :itemId")
    int takeOff(@Param("tenantId") UUID tenantId, @Param("rackId") UUID rackId, @Param("itemId") UUID itemId);
}
