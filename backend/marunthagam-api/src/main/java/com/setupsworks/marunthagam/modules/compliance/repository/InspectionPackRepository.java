package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.ComplianceMedicine;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** What the inspection pack lists besides the registers: licences (the tenancy module owns the table) and destroyed stock. */
public interface InspectionPackRepository extends Repository<ComplianceMedicine, UUID> {

    interface Licence {
        String getKind();

        String getNumber();

        LocalDate getValidTo();
    }

    interface Destruction {
        String getDocNo();

        LocalDate getDestroyedOn();

        String getLocation();

        String getAgency();

        String getStatus();

        String getNotes();
    }

    @Query(nativeQuery = true, value = """
            select l.kind as kind, l.number as number, l.valid_to as validTo
              from licence l where l.tenant_id = :tenantId order by l.kind, l.number""")
    List<Licence> licences(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select d.doc_no as docNo, d.destroyed_on as destroyedOn, d.location as location, d.agency as agency,
                   d.status as status, d.notes as notes
              from stock_destruction d
             where d.tenant_id = :tenantId and d.destroyed_on between :from and :to
             order by d.destroyed_on, d.doc_no""")
    List<Destruction> destructions(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
