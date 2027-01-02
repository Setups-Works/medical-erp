package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderEmail;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The emails sent for purchase orders: insert only. */
public interface PurchaseOrderEmailRepository extends JpaRepository<PurchaseOrderEmail, UUID> {

    interface SentEmail {

        String getSentTo();

        String getStatus();

        Instant getSentAt();

        String getSentByName();
    }

    /** Newest first. */
    @Query("""
            select e.sentTo as sentTo, e.status as status, e.sentAt as sentAt, u.fullName as sentByName
              from PurchaseOrderEmail e left join PurchaseStaff u on u.id = e.sentBy and u.tenantId = e.tenantId
             where e.tenantId = :tenantId and e.orderId = :orderId order by e.sentAt desc, e.id desc""")
    List<SentEmail> findNewest(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId, Limit limit);
}
