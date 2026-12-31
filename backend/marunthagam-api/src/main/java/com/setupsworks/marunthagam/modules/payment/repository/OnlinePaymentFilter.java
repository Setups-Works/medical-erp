package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest.Status;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Which online payments a list shows, of these branches; {@code from} and {@code before} are optional. Requests that
 * never became something to pay are left out.
 */
public record OnlinePaymentFilter(UUID tenantId, Collection<UUID> branchIds, Show show, Instant from, Instant before) {

    /** UNBILLED: paid, on no bill and not all refunded. REFUNDED: anything was sent back. */
    public enum Show { UNBILLED, PAID, REFUNDED, ALL }

    public static final Sort NEWEST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

    public Specification<OnlinePaymentRequest> toSpecification() {
        return (request, query, cb) -> {
            if (branchIds.isEmpty()) {
                return cb.disjunction();
            }
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(request.get("tenantId"), tenantId));
            all.add(request.get("branchId").in(branchIds));
            all.add(request.get("status").in(Status.STARTING, Status.FAILED).not());
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(request.<Instant>get("createdAt"), from));
            }
            if (before != null) {
                all.add(cb.lessThan(request.<Instant>get("createdAt"), before));
            }
            if (show == Show.PAID || show == Show.UNBILLED) {
                all.add(cb.equal(request.get("status"), Status.PAID));
            }
            if (show == Show.UNBILLED) {
                all.add(cb.isNull(request.get("invoiceId")));
                all.add(cb.lessThan(sentBack(request, query, cb), request.<BigDecimal>get("amount")));
            }
            if (show == Show.REFUNDED) {
                all.add(cb.greaterThan(sentBack(request, query, cb), BigDecimal.ZERO));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    private static Subquery<BigDecimal> sentBack(Root<OnlinePaymentRequest> request, CriteriaQuery<?> query,
            CriteriaBuilder cb) {
        Subquery<BigDecimal> sum = query.subquery(BigDecimal.class);
        Root<OnlinePaymentRefund> refund = sum.from(OnlinePaymentRefund.class);
        return sum.select(cb.coalesce(cb.sum(refund.<BigDecimal>get("amount")), BigDecimal.ZERO))
                .where(cb.equal(refund.get("tenantId"), request.get("tenantId")),
                        cb.equal(refund.get("requestId"), request.get("id")),
                        cb.notEqual(refund.get("status"), OnlinePaymentRefund.Status.FAILED));
    }
}
