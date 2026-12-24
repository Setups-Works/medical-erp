package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Cheque formats, books and leaves (ACC-16). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class ChequeStore {

    public record Format(UUID id, String name, BigDecimal widthMm, BigDecimal heightMm, BigDecimal dateX, BigDecimal dateY, BigDecimal payeeX, BigDecimal payeeY, BigDecimal wordsX, BigDecimal wordsY, BigDecimal amountX,
            BigDecimal amountY, BigDecimal crossingX, BigDecimal crossingY, String dateFormat, boolean active, long version) {
    }

    public record Book(UUID id, UUID bankAccountId, String bankName, String last4, UUID formatId, String formatName, int fromNo, int toNo, int digits, String status, Instant createdAt, long version) {
    }

    public record Leaf(UUID id, UUID bookId, int leafNo, String status, String payee, BigDecimal amount, LocalDate chequeDate, UUID supplierPaymentId, String memo, String reason, Instant issuedAt, Instant clearedAt,
            long version) {
    }

    /** A leaf with its book's bank and digits, for the register. */
    public record Entry(Leaf leaf, int digits, String bankName, String last4) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ChequeStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant in(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    // ------------------------------------------------------------------ formats

    private static final String FORMAT = "select id, name, width_mm, height_mm, date_x, date_y, payee_x, payee_y, words_x, words_y, amount_x, amount_y, crossing_x, crossing_y, date_format, is_active, version from cheque_format ";

    private static Format format(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Format(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getBigDecimal(14), rs.getString(15), rs.getBoolean(16), rs.getLong(17));
    }

    public List<Format> formats(UUID tenantId) {
        return jdbc.query(FORMAT + "where tenant_id = :tenantId order by lower(name)", t(tenantId), ChequeStore::format);
    }

    public Optional<Format> format(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(FORMAT + "where tenant_id = :tenantId and id = :id" + (forUpdate ? " for update" : ""), t(tenantId).addValue("id", id), ChequeStore::format).stream().findFirst();
    }

    /** The platform's starting layouts become the business's own the first time it needs one. */
    public void seedFormats(UUID tenantId, UUID userId, Instant now) {
        jdbc.update("""
                insert into cheque_format (id, tenant_id, name, width_mm, height_mm, date_x, date_y, payee_x, payee_y, words_x, words_y, amount_x, amount_y, crossing_x, crossing_y, date_format, created_at, created_by, updated_at, updated_by)
                select gen_random_uuid(), :tenantId, s.name, s.width_mm, s.height_mm, s.date_x, s.date_y, s.payee_x, s.payee_y, s.words_x, s.words_y, s.amount_x, s.amount_y, s.crossing_x, s.crossing_y, s.date_format, :now, :u, :now, :u
                  from system_cheque_format s
                 where not exists (select 1 from cheque_format f where f.tenant_id = :tenantId)""", t(tenantId).addValue("now", ts(now)).addValue("u", userId));
    }

    public boolean formatNameTaken(UUID tenantId, String name, UUID except) {
        Long n = jdbc.queryForObject("select count(*) from cheque_format where tenant_id = :tenantId and lower(name) = lower(:n) and (cast(:x as uuid) is null or id <> :x)", t(tenantId).addValue("n", name).addValue("x", except, java.sql.Types.OTHER), Long.class);
        return n != null && n > 0;
    }

    public UUID insertFormat(UUID tenantId, Format f, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into cheque_format (id, tenant_id, name, width_mm, height_mm, date_x, date_y, payee_x, payee_y, words_x, words_y, amount_x, amount_y, crossing_x, crossing_y, date_format, is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :w, :h, :dx, :dy, :px, :py, :wx, :wy, :ax, :ay, :cx, :cy, :df, true, :now, :u, :now, :u)""", formatParams(tenantId, f).addValue("id", id).addValue("now", ts(now)).addValue("u", userId));
        return id;
    }

    public void updateFormat(UUID tenantId, UUID id, Format f, UUID userId, Instant now) {
        jdbc.update("""
                update cheque_format set name = :name, width_mm = :w, height_mm = :h, date_x = :dx, date_y = :dy, payee_x = :px, payee_y = :py, words_x = :wx, words_y = :wy, amount_x = :ax, amount_y = :ay,
                       crossing_x = :cx, crossing_y = :cy, date_format = :df, is_active = :active, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id""",
                formatParams(tenantId, f).addValue("id", id).addValue("active", f.active()).addValue("now", ts(now)).addValue("u", userId));
    }

    private static MapSqlParameterSource formatParams(UUID tenantId, Format f) {
        return t(tenantId).addValue("name", f.name()).addValue("w", f.widthMm()).addValue("h", f.heightMm()).addValue("dx", f.dateX()).addValue("dy", f.dateY()).addValue("px", f.payeeX()).addValue("py", f.payeeY())
                .addValue("wx", f.wordsX()).addValue("wy", f.wordsY()).addValue("ax", f.amountX()).addValue("ay", f.amountY()).addValue("cx", f.crossingX()).addValue("cy", f.crossingY()).addValue("df", f.dateFormat());
    }

    // ------------------------------------------------------------------ books

    private static final String BOOK = """
            select b.id, b.bank_account_id, a.bank_name, a.account_last4, b.format_id, f.name, b.from_no, b.to_no, b.digits, b.status, b.created_at, b.version
              from cheque_book b join bank_account a on a.id = b.bank_account_id join cheque_format f on f.id = b.format_id and f.tenant_id = b.tenant_id """.stripTrailing() + " ";

    private static Book book(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Book(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getString(10),
                in(rs.getTimestamp(11)), rs.getLong(12));
    }

    public List<Book> books(UUID tenantId, String status) {
        MapSqlParameterSource p = t(tenantId);
        String w = "where b.tenant_id = :tenantId";
        if (status != null) {
            w += " and b.status = :status";
            p.addValue("status", status);
        }
        return jdbc.query(BOOK + w + " order by b.created_at desc, b.from_no", p, ChequeStore::book);
    }

    public Optional<Book> book(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(BOOK + "where b.tenant_id = :tenantId and b.id = :id" + (forUpdate ? " for update of b" : ""), t(tenantId).addValue("id", id), ChequeStore::book).stream().findFirst();
    }

    public boolean rangeTaken(UUID tenantId, UUID bankAccountId, int from, int to) {
        Long n = jdbc.queryForObject("select count(*) from cheque_book where tenant_id = :tenantId and bank_account_id = :b and from_no <= :to and to_no >= :from", t(tenantId).addValue("b", bankAccountId).addValue("from", from).addValue("to", to), Long.class);
        return n != null && n > 0;
    }

    public UUID insertBook(UUID tenantId, UUID bankAccountId, UUID formatId, int from, int to, int digits, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("insert into cheque_book (id, tenant_id, bank_account_id, format_id, from_no, to_no, digits, created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :b, :f, :from, :to, :d, :now, :u, :now, :u)",
                t(tenantId).addValue("id", id).addValue("b", bankAccountId).addValue("f", formatId).addValue("from", from).addValue("to", to).addValue("d", digits).addValue("now", ts(now)).addValue("u", userId));
        for (int no = from; no <= to; no++) {
            jdbc.update("insert into cheque_leaf (id, tenant_id, book_id, leaf_no, created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :bk, :no, :now, :u, :now, :u)",
                    t(tenantId).addValue("id", Uuids.v7()).addValue("bk", id).addValue("no", no).addValue("now", ts(now)).addValue("u", userId));
        }
        return id;
    }

    public void closeBook(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("update cheque_book set status = 'CLOSED', updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id", t(tenantId).addValue("id", id).addValue("now", ts(now)).addValue("u", userId));
    }

    /** Leaves per status of every book of the tenant: book id -> {unused, issued, cleared, cancelled, void}. */
    public java.util.Map<UUID, long[]> counts(UUID tenantId) {
        java.util.Map<UUID, long[]> out = new java.util.HashMap<>();
        jdbc.query("select book_id, status, count(*) from cheque_leaf where tenant_id = :tenantId group by book_id, status", t(tenantId), rs -> {
            long[] c = out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new long[5]);
            int i = switch (rs.getString(2)) {
                case "UNUSED" -> 0;
                case "ISSUED" -> 1;
                case "CLEARED" -> 2;
                case "CANCELLED" -> 3;
                default -> 4;
            };
            c[i] = rs.getLong(3);
        });
        return out;
    }

    // ------------------------------------------------------------------ leaves

    private static final String LEAF = "select l.id, l.book_id, l.leaf_no, l.status, l.payee, l.amount, l.cheque_date, l.supplier_payment_id, l.memo, l.reason, l.issued_at, l.cleared_at, l.version from cheque_leaf l ";

    private static Leaf leaf(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Date d = rs.getDate(7);
        return new Leaf(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), d == null ? null : d.toLocalDate(), rs.getObject(8, UUID.class), rs.getString(9),
                rs.getString(10), in(rs.getTimestamp(11)), in(rs.getTimestamp(12)), rs.getLong(13));
    }

    public List<Leaf> leaves(UUID tenantId, UUID bookId) {
        return jdbc.query(LEAF + "where l.tenant_id = :tenantId and l.book_id = :b order by l.leaf_no", t(tenantId).addValue("b", bookId), ChequeStore::leaf);
    }

    public Optional<Leaf> leaf(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(LEAF + "where l.tenant_id = :tenantId and l.id = :id" + (forUpdate ? " for update of l" : ""), t(tenantId).addValue("id", id), ChequeStore::leaf).stream().findFirst();
    }

    /** The leaf to issue: the named number, or the lowest unused one; locked for update. */
    public Optional<Leaf> leafToIssue(UUID tenantId, UUID bookId, Integer leafNo) {
        return jdbc.query(LEAF + "where l.tenant_id = :tenantId and l.book_id = :b and l.status = 'UNUSED'" + (leafNo == null ? "" : " and l.leaf_no = :no") + " order by l.leaf_no limit 1 for update of l",
                t(tenantId).addValue("b", bookId).addValue("no", leafNo, java.sql.Types.INTEGER), ChequeStore::leaf).stream().findFirst();
    }

    public Optional<Leaf> byIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(LEAF + "where l.tenant_id = :tenantId and l.idempotency_key = :k", t(tenantId).addValue("k", key), ChequeStore::leaf).stream().findFirst();
    }

    public boolean paymentLinked(UUID tenantId, UUID paymentId) {
        Long n = jdbc.queryForObject("select count(*) from cheque_leaf where tenant_id = :tenantId and supplier_payment_id = :p and status in ('ISSUED', 'CLEARED')", t(tenantId).addValue("p", paymentId), Long.class);
        return n != null && n > 0;
    }

    public boolean paymentExists(UUID tenantId, UUID paymentId) {
        Long n = jdbc.queryForObject("select count(*) from supplier_payment where tenant_id = :tenantId and id = :p", t(tenantId).addValue("p", paymentId), Long.class);
        return n != null && n > 0;
    }

    public void issue(UUID tenantId, UUID id, String payee, BigDecimal amount, LocalDate date, UUID paymentId, String memo, UUID key, UUID userId, Instant now) {
        jdbc.update("""
                update cheque_leaf set status = 'ISSUED', payee = :payee, amount = :amount, cheque_date = :date, supplier_payment_id = :pay, memo = :memo, idempotency_key = :key, issued_at = :now, updated_at = :now, updated_by = :u, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                t(tenantId).addValue("id", id).addValue("payee", payee).addValue("amount", amount).addValue("date", Date.valueOf(date)).addValue("pay", paymentId, java.sql.Types.OTHER).addValue("memo", memo).addValue("key", key, java.sql.Types.OTHER)
                        .addValue("now", ts(now)).addValue("u", userId));
    }

    public void setStatus(UUID tenantId, UUID id, String status, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update cheque_leaf set status = :s, reason = :r, cleared_at = case when :s = 'CLEARED' then :now else cleared_at end, closed_at = case when :s in ('CANCELLED', 'VOID') then :now else closed_at end,
                       updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id""",
                t(tenantId).addValue("id", id).addValue("s", status).addValue("r", reason).addValue("now", ts(now)).addValue("u", userId));
    }

    // ------------------------------------------------------------------ register

    private static String regWhere(String status, UUID bookId, String like, LocalDate from, LocalDate to, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder(" where l.tenant_id = :tenantId and l.status <> 'UNUSED'");
        if (status != null) {
            w.append(" and l.status = :status");
            p.addValue("status", status);
        }
        if (bookId != null) {
            w.append(" and l.book_id = :book");
            p.addValue("book", bookId);
        }
        if (like != null) {
            w.append(" and (lower(l.payee) like :like escape '\\' or cast(l.leaf_no as text) like :like escape '\\' or lower(coalesce(l.memo, '')) like :like escape '\\')");
            p.addValue("like", like);
        }
        if (from != null) {
            w.append(" and l.cheque_date >= :from");
            p.addValue("from", Date.valueOf(from));
        }
        if (to != null) {
            w.append(" and l.cheque_date <= :to");
            p.addValue("to", Date.valueOf(to));
        }
        return w.toString();
    }

    private static final String REG_FROM = " from cheque_leaf l join cheque_book b on b.id = l.book_id and b.tenant_id = l.tenant_id join bank_account a on a.id = b.bank_account_id ";

    public long registerCount(UUID tenantId, String status, UUID bookId, String like, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = t(tenantId);
        Long n = jdbc.queryForObject("select count(*)" + REG_FROM + regWhere(status, bookId, like, from, to, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Entry> register(UUID tenantId, String status, UUID bookId, String like, LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource p = t(tenantId).addValue("o", offset).addValue("n", limit);
        String w = regWhere(status, bookId, like, from, to, p);
        return jdbc.query("select l.id, l.book_id, l.leaf_no, l.status, l.payee, l.amount, l.cheque_date, l.supplier_payment_id, l.memo, l.reason, l.issued_at, l.cleared_at, l.version, b.digits, a.bank_name, a.account_last4"
                + REG_FROM + w + " order by l.cheque_date desc, l.leaf_no desc, l.id offset :o limit :n", p, (rs, n) -> new Entry(leaf(rs, n), rs.getInt(14), rs.getString(15), rs.getString(16)));
    }

    /** issued, cleared, cancelled, and the total of the issued but not yet cleared. */
    public Object[] registerSummary(UUID tenantId) {
        return jdbc.query("select count(*) filter (where status = 'ISSUED'), count(*) filter (where status = 'CLEARED'), count(*) filter (where status = 'CANCELLED'), coalesce(sum(amount) filter (where status = 'ISSUED'), 0) from cheque_leaf where tenant_id = :tenantId", t(tenantId),
                rs -> rs.next() ? new Object[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getBigDecimal(4) } : new Object[] { 0L, 0L, 0L, BigDecimal.ZERO });
    }
}
