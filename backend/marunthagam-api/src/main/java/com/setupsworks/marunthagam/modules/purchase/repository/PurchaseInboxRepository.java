package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInboxBill;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** A business's private bill address and the senders it knows. Both are written with "insert or replace". */
public interface PurchaseInboxRepository extends Repository<PurchaseInboxBill, UUID> {

    interface Inbox {

        String getToken();

        UUID getBranchId();
    }

    /** Whose address it is, and the person bills are drafted as. */
    interface Owner {

        UUID getTenantId();

        UUID getRunAs();
    }

    /** Needs no signed-in business: a database function that answers only this. */
    @Query(nativeQuery = true, value = """
            select tenant_id as "tenantId", run_as as "runAs" from purchase_inbox_owner(:token)""")
    Optional<Owner> findOwner(@Param("token") String token);

    @Query(nativeQuery = true, value = """
            select token as "token", branch_id as "branchId" from purchase_inbox where tenant_id = :tenantId""")
    Optional<Inbox> findInbox(@Param("tenantId") UUID tenantId);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into purchase_inbox (tenant_id, token, branch_id, run_as, created_at, created_by, updated_at,
                                        updated_by)
            values (:tenantId, :token, :branchId, :by, :now, :by, :now, :by)
            on conflict (tenant_id) do update set token = excluded.token, branch_id = excluded.branch_id,
                   run_as = excluded.run_as, updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                   version = purchase_inbox.version + 1""")
    void saveInbox(@Param("tenantId") UUID tenantId, @Param("token") String token, @Param("branchId") UUID branchId,
            @Param("by") UUID by, @Param("now") Instant now);

    @Query(nativeQuery = true, value = """
            select party_id from purchase_inbox_sender where tenant_id = :tenantId and email = :email""")
    Optional<UUID> findSupplierOf(@Param("tenantId") UUID tenantId, @Param("email") String email);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into purchase_inbox_sender (tenant_id, email, party_id, created_at, created_by, updated_at,
                                               updated_by)
            values (:tenantId, :email, :supplierId, :now, :by, :now, :by)
            on conflict (tenant_id, email) do update set party_id = excluded.party_id,
                   updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                   version = purchase_inbox_sender.version + 1""")
    void saveSender(@Param("tenantId") UUID tenantId, @Param("email") String email, @Param("supplierId") UUID supplierId,
            @Param("by") UUID by, @Param("now") Instant now);
}
