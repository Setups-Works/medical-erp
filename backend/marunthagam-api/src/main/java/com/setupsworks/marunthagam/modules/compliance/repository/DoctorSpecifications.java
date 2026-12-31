package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorDetails;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Doctor list's filters and order. */
public final class DoctorSpecifications {

    private DoctorSpecifications() {
    }

    /** Name, registration no., clinic or phone containing {@code q}; names starting with it first, then by name. */
    public static Specification<Doctor> matching(UUID tenantId, String q, Boolean active) {
        return (doctor, query, cb) -> {
            Path<DoctorDetails> details = doctor.get("details");
            Expression<String> name = cb.lower(details.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(doctor.get("tenantId"), tenantId));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(name, contains, SearchText.ESCAPE),
                        cb.like(cb.lower(details.get("regNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(details.get("clinic")), contains, SearchText.ESCAPE),
                        cb.like(details.get("phone"), contains, SearchText.ESCAPE)));
                order.add(cb.asc(cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1)));
            }
            if (active != null) {
                where.add(cb.equal(details.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Doctor.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(doctor.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
