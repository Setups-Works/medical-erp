package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.Instant;
import java.util.function.Function;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** The batch category list and its two counts (IJX-03); a single category is the {@link BatchCategoryRepository}'s. */
@Repository
public class BatchCategoryQueries {

    public record Row(UUID id, String code, String name, String description, boolean active, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** How many categories match the search, active and inactive (the status filter does not apply to these). */
    public record Counts(long active, long inactive) {
    }

    private static final String SELECT = "select id, code, name, description, is_active, updated_at, version "
            + "from batch_category where tenant_id = :tenantId";

    private static final String NAME_KEY = "lower(regexp_replace(name, '\\s', '', 'g'))";

    private static final Function<SqlRow, Row> ROW = row -> new Row(row.uuid("id"), row.text("code"), row.text("name"), row.text("description"),
                    row.flag("is_active"),
            row.instant("updated_at"), row.count("version"));

    private final NativeSql db;

    BatchCategoryQueries(NativeSql db) {
        this.db = db;
    }

    /** Codes or names containing {@code q} (case-insensitive), those starting with it first, then by name. */
    public Page page(UUID tenantId, String q, Boolean active, int offset, int limit) {
        SqlValues p = SqlValues.of("tenantId", tenantId).and("offset", offset)
                .and("limit", limit);
        String where = search(p, q);
        if (active != null) {
            where += " and is_active = :active";
            p.and("active", active);
        }
        long total = db.count("select count(*) from batch_category where tenant_id = :tenantId" + where, p);
        String order = q == null ? " order by lower(name), code, id"
                : " order by (lower(code) like :starts escape '!' or lower(name) like :starts escape '!') desc,"
                        + " lower(name), code, id";
        return new Page(db.list(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total);
    }

    public Counts counts(UUID tenantId, String q) {
        SqlValues p = SqlValues.of("tenantId", tenantId);
        String where = search(p, q);
        return db.one("""
                select count(*) filter (where is_active) as active, count(*) filter (where not is_active) as inactive
                  from batch_category where tenant_id = :tenantId""" + where, p,
                row -> new Counts(row.count("active"), row.count("inactive")));
    }

    /** The same rule as {@code ux_batch_category_name}: ignoring case and spaces. */
    public boolean nameTaken(UUID tenantId, String nameKey, UUID exceptId) {
        return db.test("select exists (select 1 from batch_category where tenant_id = "
                + ":tenantId and " + NAME_KEY + " = :key and id <> :id)",
                SqlValues.of("tenantId", tenantId).and("key", nameKey)
                        .and("id", exceptId == null ? new UUID(0, 0) : exceptId));
    }

    private static String search(SqlValues p, String q) {
        if (q == null) {
            return "";
        }
        p.and("q", SearchText.contains(q)).and("starts", SearchText.startsWith(q));
        return " and (lower(code) like :q escape '!' or lower(name) like :q escape '!')";
    }
}
