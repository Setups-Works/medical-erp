package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemField;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.StorageCondition;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.springframework.data.jpa.domain.Specification;

/**
 * The filters and orders of everything that lists medicines. A search text is matched in the database's search column
 * (name, brand, generic name, composition, code). Ties are broken by id, so pages never overlap.
 */
public final class ItemSpecifications {

    private ItemSpecifications() {
    }

    /** The Medicine list: names that start with the search first, then by name. */
    public static Specification<Item> list(ItemFilter f) {
        return (item, query, cb) -> {
            List<Order> order = new ArrayList<>();
            if (f.search() != null) {
                order.add(cb.asc(startsWithFirst(item, cb, f.search())));
            }
            withManufacturer(item, query, cb, order);
            return matches(item, cb, f);
        };
    }

    /** The same medicines for a file: always by name, so it reads the same however it was filtered. */
    public static Specification<Item> byName(ItemFilter f) {
        return (item, query, cb) -> {
            withManufacturer(item, query, cb, new ArrayList<>());
            return matches(item, cb, f);
        };
    }

    /**
     * The medicines of the filter on which at least one of these fields differs from its new value, by name.
     * {@code category} is the group behind the category's name in {@code changes}, null for none.
     */
    public static Specification<Item> changing(ItemFilter f, Map<BulkItemField, String> changes, Category category) {
        return (item, query, cb) -> {
            // No join on purpose: these rows get locked, and PostgreSQL can't lock the empty side of an outer join.
            orderRows(item, query, cb, new ArrayList<>());
            List<Predicate> differs = new ArrayList<>();
            changes.forEach((field, value) -> {
                Path<?> now = item.get(attribute(field));
                if (value == null) {
                    differs.add(cb.isNotNull(now));
                    return;
                }
                differs.add(cb.or(cb.isNull(now), switch (field) {
                    case CATEGORY -> cb.notEqual(now.get("id"), category.getId());
                    case MAX_DISCOUNT -> cb.notEqual(now, new BigDecimal(value));
                    case HSN_CODE, BRAND, DOSAGE_FORM -> cb.notEqual(now, value);
                }));
            });
            return cb.and(matches(item, cb, f), cb.or(differs.toArray(Predicate[]::new)));
        };
    }

    /** The medicines of the filter whose usual sale discount is above this maximum (the table refuses that pair). */
    public static Specification<Item> usualDiscountAbove(ItemFilter f, BigDecimal cap) {
        return (item, query, cb) -> cb.and(matches(item, cb, f), cb.greaterThan(item.get("saleDiscountPct"), cap));
    }

    /** The Discontinued items page: newest date first, then by name. */
    public static Specification<Item> discontinued(UUID tenantId, String search) {
        return (item, query, cb) -> {
            if (isRows(query)) {
                item.fetch("replacement", JoinType.LEFT);
            }
            List<Order> order = new ArrayList<>();
            order.add(cb.desc(item.get("discontinuedAt")));
            withManufacturer(item, query, cb, order);
            Predicate flagged = cb.and(cb.equal(item.get("tenantId"), tenantId), cb.isNotNull(item.get("discontinuedAt")));
            return search == null ? flagged : cb.and(flagged, contains(item, cb, search));
        };
    }

    /** The type-ahead search over active medicines: the scanned one first, then an exact code, then names that start so. */
    public static Specification<Item> typeAhead(UUID tenantId, String text, UUID scannedItemId) {
        return (item, query, cb) -> {
            List<Order> order = new ArrayList<>();
            Predicate found = contains(item, cb, text);
            if (scannedItemId != null) {
                Predicate scanned = cb.equal(item.get("id"), scannedItemId);
                found = cb.or(found, scanned);
                order.add(cb.asc(first(cb, scanned)));
            }
            order.add(cb.asc(first(cb, cb.equal(cb.lower(item.get("code")), text.toLowerCase(Locale.ROOT)))));
            order.add(cb.asc(startsWithFirst(item, cb, text)));
            withManufacturer(item, query, cb, order);
            return cb.and(cb.equal(item.get("tenantId"), tenantId), cb.isTrue(item.get("active")), found);
        };
    }

    /** Medicines kept under a cold-chain storage condition, by condition then name. {@code q}: name or code. */
    public static Specification<Item> coldChain(UUID tenantId, String q, UUID storageConditionId, boolean includeInactive) {
        return (item, query, cb) -> {
            Join<Item, StorageCondition> storage = item.join("storageCondition");
            if (isRows(query)) {
                item.fetch("storageCondition");
            }
            List<Order> order = new ArrayList<>();
            order.add(cb.asc(cb.lower(storage.get("name"))));
            withManufacturer(item, query, cb, order);
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(item.get("tenantId"), tenantId));
            where.add(cb.isTrue(storage.get("coldChain")));
            if (!includeInactive) {
                where.add(cb.isTrue(item.get("active")));
            }
            if (storageConditionId != null) {
                where.add(cb.equal(storage.get("id"), storageConditionId));
            }
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(cb.lower(item.get("name")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(item.get("code")), contains, SearchText.ESCAPE)));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /**
     * The same name (ignoring case and extra spaces) and the same pack; an empty value only matches an empty one.
     * Builder's choice, Prakalya to confirm: this is what "the same medicine" means, the table has no rule of its own.
     */
    public static Specification<Item> sameNameAndPack(UUID tenantId, String name, String packType,
            BigDecimal packQuantity, String packLabel) {
        return (item, query, cb) -> cb.and(cb.equal(item.get("tenantId"), tenantId),
                cb.equal(item.get("nameKey"), normalise(name)), sameText(item, cb, "packType", packType),
                packQuantity == null ? cb.isNull(item.get("packQuantity"))
                        : cb.equal(item.get("packQuantity"), packQuantity),
                sameText(item, cb, "packLabel", packLabel));
    }

    /** Lower-case, spaces collapsed, empty for null: the shape {@link #sameNameAndPack} compares with. */
    public static String normalise(String s) {
        return s == null ? "" : SearchText.tidy(s).toLowerCase(Locale.ROOT);
    }

    private static Predicate sameText(Root<Item> item, CriteriaBuilder cb, String attribute, String value) {
        return cb.equal(cb.coalesce(cb.lower(cb.trim(item.<String>get(attribute))), ""), normalise(value));
    }

    private static Predicate matches(Root<Item> item, CriteriaBuilder cb, ItemFilter f) {
        List<Predicate> where = new ArrayList<>();
        where.add(cb.equal(item.get("tenantId"), f.tenantId()));
        if (f.search() != null) {
            where.add(contains(item, cb, f.search()));
        }
        if (f.manufacturerId() != null) {
            where.add(cb.equal(item.get("manufacturer").get("id"), f.manufacturerId()));
        }
        if (f.dosageForm() != null) {
            where.add(cb.equal(cb.lower(item.get("dosageForm")), f.dosageForm().toLowerCase(Locale.ROOT)));
        }
        if (ItemFilter.NO_SCHEDULE.equals(f.schedule())) {
            where.add(cb.isNull(item.get("schedule")));
        } else if (f.schedule() != null) {
            where.add(cb.equal(item.get("schedule"), f.schedule()));
        }
        if (f.active() != null) {
            where.add(cb.equal(item.get("active"), f.active()));
        }
        return cb.and(where.toArray(Predicate[]::new));
    }

    private static Predicate contains(Root<Item> item, CriteriaBuilder cb, String text) {
        return cb.like(item.get("searchText"), SearchText.contains(text), SearchText.ESCAPE);
    }

    private static Expression<Integer> startsWithFirst(Root<Item> item, CriteriaBuilder cb, String text) {
        return first(cb, cb.like(cb.lower(item.get("name")), SearchText.startsWith(text), SearchText.ESCAPE));
    }

    private static Expression<Integer> first(CriteriaBuilder cb, Predicate which) {
        return cb.<Integer>selectCase().when(which, 0).otherwise(1);
    }

    private static void withManufacturer(Root<Item> item, CriteriaQuery<?> query, CriteriaBuilder cb, List<Order> order) {
        if (isRows(query)) {
            item.fetch("manufacturer", JoinType.LEFT);
        }
        orderRows(item, query, cb, order);
    }

    /** {@code order}, then name and id. */
    private static void orderRows(Root<Item> item, CriteriaQuery<?> query, CriteriaBuilder cb, List<Order> order) {
        if (isRows(query)) {
            order.add(cb.asc(cb.lower(item.get("name"))));
            order.add(cb.asc(item.get("id")));
            query.orderBy(order);
        }
    }

    /** Spring Data runs the same specification for the totals, where a fetch or an order is not allowed. */
    private static boolean isRows(CriteriaQuery<?> query) {
        return Item.class.equals(query.getResultType());
    }

    private static String attribute(BulkItemField field) {
        return switch (field) {
            case HSN_CODE -> "hsnCode";
            case BRAND -> "brand";
            case DOSAGE_FORM -> "dosageForm";
            case CATEGORY -> "category";
            case MAX_DISCOUNT -> "maxDiscountPct";
        };
    }
}
