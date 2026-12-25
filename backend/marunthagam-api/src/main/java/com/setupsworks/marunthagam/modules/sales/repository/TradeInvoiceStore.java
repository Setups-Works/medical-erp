package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * What the printed wholesale invoice (DOC-07) says besides the invoice itself: the buyer, the salesman, the due date and the
 * dues, kept on the invoice from the moment it is posted. Plain JDBC under the caller's RLS tenant, also filtering on tenant_id.
 */
@Repository
public class TradeInvoiceStore {

    /** The retailer and its salesman as the masters have them now. Any part may be null. */
    public record Buyer(String code, String address, String pincode, String phone, String licences, UUID salesmanId,
            String salesmanName, String salesmanMobile) {
    }

    /** As kept on the invoice. {@code dueDate} is null on an invoice posted before these were kept. */
    public record Snapshot(Buyer buyer, LocalDate dueDate, BigDecimal outstanding, Integer dueBills) {
    }

    /** The parts of a line only the wholesale paper shows. */
    public record LineExtra(int lineNo, String packLabel, String manufacturerName) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    TradeInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The billing address first, else the oldest one; the drug licences still valid on {@code on}. */
    public Optional<Buyer> buyer(UUID tenantId, UUID partyId, LocalDate on) {
        return jdbc.query("""
                select p.code, a.address, a.pincode, p.phone, s.id as salesman_id, s.name as salesman_name, s.mobile as salesman_mobile,
                       (select left(string_agg(l.number, ', ' order by l.form, l.number), 300) from party_licence l
                         where l.tenant_id = p.tenant_id and l.party_id = p.id and l.kind = 'DRUG' and l.valid_to >= :on) as licences
                  from party p
                  left join lateral (select concat_ws(', ', x.line1, x.line2, x.city) as address, x.pincode from party_address x
                                      where x.tenant_id = p.tenant_id and x.party_id = p.id
                                      order by (x.address_type = 'BILLING') desc, x.created_at limit 1) a on true
                  left join customer_sales_setup c on c.tenant_id = p.tenant_id and c.party_id = p.id
                  left join salesman s on s.tenant_id = c.tenant_id and s.id = c.salesman_id
                 where p.tenant_id = :t and p.id = :party""",
                new MapSqlParameterSource("t", tenantId).addValue("party", partyId).addValue("on", on),
                (rs, n) -> new Buyer(rs.getString("code"), rs.getString("address"), rs.getString("pincode"), rs.getString("phone"),
                        rs.getString("licences"), rs.getObject("salesman_id", UUID.class), rs.getString("salesman_name"),
                        rs.getString("salesman_mobile"))).stream().findFirst();
    }

    /** Written once, in the transaction that posts the invoice. */
    public void keep(UUID tenantId, UUID invoiceId, Snapshot s) {
        Buyer b = s.buyer();
        jdbc.update("""
                update sales_invoice set due_date = :due, salesman_id = :sid, salesman_name = :sname, salesman_mobile = :smobile,
                       buyer_code = :code, buyer_address = :address, buyer_pincode = :pin, buyer_phone = :phone, buyer_licences = :dl,
                       outstanding_total = :outstanding, due_bill_count = :bills
                 where tenant_id = :t and id = :i and due_date is null""",
                new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId).addValue("due", s.dueDate())
                        .addValue("sid", b.salesmanId(), Types.OTHER).addValue("sname", b.salesmanName()).addValue("smobile", b.salesmanMobile())
                        .addValue("code", b.code()).addValue("address", b.address()).addValue("pin", b.pincode())
                        .addValue("phone", b.phone()).addValue("dl", b.licences())
                        .addValue("outstanding", s.outstanding()).addValue("bills", s.dueBills()));
    }

    public Optional<Snapshot> kept(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select due_date, salesman_id, salesman_name, salesman_mobile, buyer_code, buyer_address, buyer_pincode, buyer_phone,
                       buyer_licences, outstanding_total, due_bill_count
                  from sales_invoice where tenant_id = :t and id = :i""", new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId),
                (rs, n) -> new Snapshot(new Buyer(rs.getString("buyer_code"), rs.getString("buyer_address"), rs.getString("buyer_pincode"),
                        rs.getString("buyer_phone"), rs.getString("buyer_licences"), rs.getObject("salesman_id", UUID.class),
                        rs.getString("salesman_name"), rs.getString("salesman_mobile")), rs.getObject("due_date", LocalDate.class),
                        rs.getBigDecimal("outstanding_total"), rs.getObject("due_bill_count", Integer.class))).stream().findFirst();
    }

    public List<LineExtra> lines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select line_no, pack_label, manufacturer_name from sales_line where tenant_id = :t and invoice_id = :i order by line_no",
                new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId),
                (rs, n) -> new LineExtra(rs.getInt("line_no"), rs.getString("pack_label"), rs.getString("manufacturer_name")));
    }

    /** The GST rates the business has on the invoice's date, for the columns of the GST table. */
    public List<BigDecimal> gstRates(UUID tenantId, LocalDate on) {
        return jdbc.queryForList("""
                select distinct rate from tax_rate
                 where tenant_id = :t and valid_from <= :on and (valid_to is null or valid_to >= :on) order by rate""",
                new MapSqlParameterSource("t", tenantId).addValue("on", on), BigDecimal.class);
    }
}
