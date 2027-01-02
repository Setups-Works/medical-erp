package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/**
 * What the purchase import remembers of a supplier: the file's columns and the supplier's item codes. Both tables are
 * keyed by the supplier and are written with "insert or replace".
 */
public interface SupplierImportRepository extends Repository<PurchaseSupplier, UUID> {

    interface ItemCode {

        String getSupplierCode();

        UUID getItemId();
    }

    /** Field key to column name, as JSON. */
    @Query(nativeQuery = true, value = """
            select cast(columns as text) from supplier_import_mapping
             where tenant_id = :tenantId and party_id = :supplierId""")
    Optional<String> findColumns(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    @Query(nativeQuery = true, value = """
            select supplier_code as "supplierCode", item_id as "itemId" from supplier_item_map
             where tenant_id = :tenantId and party_id = :supplierId order by supplier_code""")
    List<ItemCode> findItemCodes(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into supplier_import_mapping (tenant_id, party_id, columns, created_at, created_by, updated_at,
                                                 updated_by)
            values (:tenantId, :supplierId, cast(:columns as jsonb), :now, :by, :now, :by)
            on conflict (tenant_id, party_id) do update set columns = excluded.columns,
                   updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                   version = supplier_import_mapping.version + 1""")
    void saveColumns(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("columns") String columnsJson, @Param("by") UUID by, @Param("now") Instant now);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into supplier_item_map (tenant_id, party_id, supplier_code, item_id, created_at, created_by,
                                           updated_at, updated_by)
            values (:tenantId, :supplierId, :code, :itemId, :now, :by, :now, :by)
            on conflict (tenant_id, party_id, supplier_code) do update set item_id = excluded.item_id,
                   updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                   version = supplier_item_map.version + 1""")
    void saveItemCode(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId, @Param("code") String code,
            @Param("itemId") UUID itemId, @Param("by") UUID by, @Param("now") Instant now);
}
