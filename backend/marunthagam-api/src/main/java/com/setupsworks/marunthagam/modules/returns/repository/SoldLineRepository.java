package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnableLine;
import com.setupsworks.marunthagam.modules.returns.domain.SoldLine;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the lines of sales invoices with what has already come back; nothing is written here. */
public interface SoldLineRepository extends Repository<SoldLine, UUID> {

    interface Returned {

        UUID getSoldLineId();

        BigDecimal getQty();
    }

    List<SoldLine> findByTenantIdAndInvoiceIdOrderByLineNo(UUID tenantId, UUID invoiceId);

    /** A draft holds what it returns; a cancelled return gives it back. */
    @Query("""
            select l.salesLineId as soldLineId, sum(l.qty) as qty from SalesReturnLine l
             where l.tenantId = :tenantId and l.salesReturn.status in ('DRAFT', 'POSTED')
               and l.salesLineId in (select s.id from SoldLine s where s.tenantId = :tenantId and s.invoiceId = :invoiceId)
             group by l.salesLineId""")
    List<Returned> returned(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    default List<ReturnableLine> returnable(UUID tenantId, UUID invoiceId) {
        Map<UUID, BigDecimal> back = returned(tenantId, invoiceId).stream()
                .collect(Collectors.toMap(Returned::getSoldLineId, Returned::getQty));
        return findByTenantIdAndInvoiceIdOrderByLineNo(tenantId, invoiceId).stream()
                .map(l -> new ReturnableLine(l, back.getOrDefault(l.getId(), BigDecimal.ZERO))).toList();
    }
}
