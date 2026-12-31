package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.CustomerSalesSetup;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerSalesSetupRepository extends JpaRepository<CustomerSalesSetup, UUID> {

    /** {@code customerId} is the key. */
    Optional<CustomerSalesSetup> findByTenantIdAndId(UUID tenantId, UUID customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CustomerSalesSetup s where s.tenantId = :tenantId and s.id = :customerId")
    Optional<CustomerSalesSetup> findForUpdate(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);

    interface RouteCustomer {

        UUID getRouteId();

        UUID getId();

        String getName();
    }

    /** The customers of every route, by name. */
    @Query("""
            select s.routeId as routeId, p.id as id, p.name as name from CustomerSalesSetup s
              join SaleParty p on p.id = s.id and p.tenantId = s.tenantId
             where s.tenantId = :tenantId and s.routeId is not null order by lower(p.name)""")
    List<RouteCustomer> findRouteCustomers(@Param("tenantId") UUID tenantId);

    @Query("select count(p) > 0 from SaleParty p where p.tenantId = :tenantId and p.id = :customerId")
    boolean customerExists(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);

    /** Moves the customer from any other route; one statement, so two people doing it at once both succeed. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into customer_sales_setup (tenant_id, party_id, route_id, created_at, created_by, updated_at, updated_by)
            values (:tenantId, :customerId, :routeId, :now, :by, :now, :by)
            on conflict (tenant_id, party_id) do update set route_id = excluded.route_id, updated_at = excluded.updated_at,
                updated_by = excluded.updated_by, version = customer_sales_setup.version + 1""")
    void putOnRoute(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId, @Param("routeId") UUID routeId,
            @Param("by") UUID by, @Param("now") Instant now);

    @Modifying
    @Query("""
            update CustomerSalesSetup s set s.routeId = null, s.updatedAt = :now, s.updatedBy = :by, s.version = s.version + 1
             where s.tenantId = :tenantId and s.id = :customerId and s.routeId = :routeId""")
    void takeOffRoute(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId, @Param("routeId") UUID routeId,
            @Param("by") UUID by, @Param("now") Instant now);
}
