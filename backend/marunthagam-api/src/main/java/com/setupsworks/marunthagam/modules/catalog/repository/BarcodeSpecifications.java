package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Barcode;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Barcode list's filters and order. */
public final class BarcodeSpecifications {

    private BarcodeSpecifications() {
    }

    /**
     * Barcodes whose code, medicine name or medicine code contains {@code q}, codes starting with it first, then by
     * medicine name and code. A null filter is left out.
     */
    public static Specification<Barcode> matching(UUID tenantId, String q, String kind) {
        return (barcode, query, cb) -> {
            Path<Object> item = barcode.get("item");
            Expression<String> code = cb.lower(barcode.get("code"));
            Expression<String> itemName = cb.lower(item.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(barcode.get("tenantId"), tenantId));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(code, contains, SearchText.ESCAPE),
                        cb.like(itemName, contains, SearchText.ESCAPE),
                        cb.like(cb.lower(item.get("code")), contains, SearchText.ESCAPE)));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.like(code, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1);
                order.add(cb.asc(rank));
            }
            if (kind != null) {
                where.add(cb.equal(barcode.get("kind"), kind));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Barcode.class.equals(query.getResultType())) {
                order.add(cb.asc(itemName));
                order.add(cb.asc(item.get("id")));
                order.add(cb.asc(barcode.get("code")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
