package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.sales.domain.DocumentMaster;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind.Field;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/** The document masters (DOC-04), one entity per {@link MasterKind}. The entity name comes from the kind, never from a request. */
@Component
public class DocumentMasterRepository {

    /** The same normalisation as the unique index: case and runs of spaces ignored. */
    private static final String SAME_NAME = "lower(function('regexp_replace', trim(m.name), '\\s+', ' ', 'g')) = lower(:name)";

    private final EntityManager em;

    DocumentMasterRepository(EntityManager em) {
        this.em = em;
    }

    /** Names (and codes, for kinds that have one) containing {@code q}, those starting with it first, then by name. */
    public Page<DocumentMaster> find(MasterKind kind, UUID tenantId, String q, Boolean active, Pageable at) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<DocumentMaster> rows = cb.createQuery(DocumentMaster.class);
        Root<? extends DocumentMaster> m = rows.from(kind.type());
        List<Order> order = new ArrayList<>();
        if (q != null) {
            order.add(cb.desc(cb.selectCase().when(matches(cb, m, kind, SearchText.contains(q).substring(1)), 1).otherwise(0)));
        }
        order.add(cb.asc(cb.lower(m.get("name"))));
        order.add(cb.asc(m.get("id")));
        rows.select(m).where(filter(cb, m, kind, tenantId, q, active)).orderBy(order);
        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<? extends DocumentMaster> c = count.from(kind.type());
        count.select(cb.count(c)).where(filter(cb, c, kind, tenantId, q, active));
        return new PageImpl<>(em.createQuery(rows).setFirstResult((int) Math.min(at.getOffset(), Integer.MAX_VALUE))
                .setMaxResults(at.getPageSize()).getResultList(), at, em.createQuery(count).getSingleResult());
    }

    private static Predicate filter(CriteriaBuilder cb, Root<? extends DocumentMaster> m, MasterKind kind, UUID tenantId,
            String q, Boolean active) {
        List<Predicate> where = new ArrayList<>(List.of(cb.equal(m.get("tenantId"), tenantId)));
        if (q != null) {
            where.add(matches(cb, m, kind, SearchText.contains(q)));
        }
        if (active != null) {
            where.add(cb.equal(m.get("active"), active));
        }
        return cb.and(where.toArray(Predicate[]::new));
    }

    private static Predicate matches(CriteriaBuilder cb, Root<? extends DocumentMaster> m, MasterKind kind, String pattern) {
        Predicate name = cb.like(cb.lower(m.get("name")), pattern, SearchText.ESCAPE);
        return kind.has(Field.CODE) ? cb.or(name, cb.like(cb.lower(m.get("code")), pattern, SearchText.ESCAPE)) : name;
    }

    /** All of a kind by name, also the inactive ones. */
    public List<? extends DocumentMaster> all(MasterKind kind, UUID tenantId) {
        return em.createQuery(from(kind) + " order by lower(m.name)", kind.type()).setParameter("tenantId", tenantId)
                .getResultList();
    }

    public boolean exists(MasterKind kind, UUID tenantId, UUID id) {
        return !em.createQuery(from(kind) + " and m.id = :id", kind.type()).setParameter("tenantId", tenantId)
                .setParameter("id", id).getResultList().isEmpty();
    }

    public Optional<DocumentMaster> findForUpdate(MasterKind kind, UUID tenantId, UUID id) {
        return em.createQuery(from(kind) + " and m.id = :id", kind.type()).setParameter("tenantId", tenantId)
                .setParameter("id", id).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream()
                .map(DocumentMaster.class::cast).findFirst();
    }

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    public boolean codeTaken(MasterKind kind, UUID tenantId, String code, UUID exceptId) {
        return taken(kind, " and m.code = :code", "code", tenantId, code, exceptId);
    }

    public boolean nameTaken(MasterKind kind, UUID tenantId, String name, UUID exceptId) {
        return taken(kind, " and " + SAME_NAME, "name", tenantId, name, exceptId);
    }

    private boolean taken(MasterKind kind, String same, String parameter, UUID tenantId, String value, UUID exceptId) {
        return !em.createQuery(from(kind) + same + " and m.id <> :except", kind.type()).setParameter("tenantId", tenantId)
                .setParameter(parameter, value).setParameter("except", exceptId == null ? new UUID(0, 0) : exceptId)
                .setMaxResults(1).getResultList().isEmpty();
    }

    /** Writes at once, so a name or code taken in the meantime shows here. */
    public void save(DocumentMaster master) {
        if (master.isNew()) {
            em.persist(master);
        }
        em.flush();
    }

    private static String from(MasterKind kind) {
        return "select m from " + kind.type().getSimpleName() + " m where m.tenantId = :tenantId";
    }
}
