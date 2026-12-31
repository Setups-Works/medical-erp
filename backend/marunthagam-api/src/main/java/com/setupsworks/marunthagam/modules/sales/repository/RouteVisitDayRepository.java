package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.RouteVisitDay;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RouteVisitDayRepository extends JpaRepository<RouteVisitDay, RouteVisitDay.Key> {

    List<RouteVisitDay> findByTenantIdOrderByWeekday(UUID tenantId);

    @Modifying
    @Query("delete from RouteVisitDay d where d.tenantId = :tenantId and d.routeId = :routeId")
    void removeDays(@Param("tenantId") UUID tenantId, @Param("routeId") UUID routeId);
}
