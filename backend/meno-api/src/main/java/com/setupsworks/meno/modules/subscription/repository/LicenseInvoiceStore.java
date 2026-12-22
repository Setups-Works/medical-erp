package com.setupsworks.meno.modules.subscription.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** MENO's license invoices and billing details (LIC-11). Insert-only; platform realm. */
@Repository
public class LicenseInvoiceStore {

    @io.swagger.v3.oas.annotations.media.Schema(name = "BillingProfile")
    public record Profile(LocalDate effectiveFrom, String legalName, String address, String gstin, String sacCode,
            @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal gstRate, String invoicePrefix, String creditPrefix) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "LicenseInvoice")
    public record Invoice(UUID id, String kind, String number, String fy, LocalDate issuedOn, UUID licenseId,
            UUID tenantId, UUID originalId, String supplierName, String supplierAddress, String supplierGstin,
            String buyerName, String buyerAddress, String buyerGstin, String buyerStateCode, String buyerStateName,
            String description, String sacCode, @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal gstRate, @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal taxable, @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal cgst,
            @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal sgst, @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal igst, @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) @io.swagger.v3.oas.annotations.media.Schema(type = "string") BigDecimal total, String reason) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    LicenseInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The details in force on a day: the newest effective date, then the newest entry. */
    public Optional<Profile> profile(LocalDate on) {
        return jdbc.query("""
                select * from platform_billing_profile where effective_from <= :on
                 order by effective_from desc, created_at desc limit 1""",
                new MapSqlParameterSource("on", Date.valueOf(on)),
                (rs, i) -> new Profile(rs.getDate("effective_from").toLocalDate(), rs.getString("legal_name"),
                        rs.getString("address"), rs.getString("gstin"), rs.getString("sac_code"),
                        rs.getBigDecimal("gst_rate"), rs.getString("invoice_prefix"), rs.getString("credit_prefix")))
                .stream().findFirst();
    }

    public void addProfile(UUID id, Profile p, UUID by, Instant now) {
        jdbc.update("""
                insert into platform_billing_profile (id, effective_from, legal_name, address, gstin, sac_code,
                    gst_rate, invoice_prefix, credit_prefix, created_by, created_at)
                values (:id, :from, :name, :address, :gstin, :sac, :rate, :inv, :cn, :by, :at)""",
                new MapSqlParameterSource("id", id).addValue("from", Date.valueOf(p.effectiveFrom()))
                        .addValue("name", p.legalName()).addValue("address", p.address()).addValue("gstin", p.gstin())
                        .addValue("sac", p.sacCode()).addValue("rate", p.gstRate()).addValue("inv", p.invoicePrefix())
                        .addValue("cn", p.creditPrefix()).addValue("by", by).addValue("at", Timestamp.from(now)));
    }

    public Optional<String> stateName(String code, LocalDate on) {
        return jdbc.queryForList("""
                select name from state where code = :code and effective_from <= :on
                   and (effective_to is null or effective_to > :on)""",
                new MapSqlParameterSource("code", code).addValue("on", Date.valueOf(on)), String.class)
                .stream().findFirst();
    }

    /** The next number of a year's series. The row lock holds until commit, so a rollback leaves no gap. */
    public int nextNumber(String fy, String kind) {
        Integer n = jdbc.queryForObject("""
                insert into platform_invoice_series (fy, kind, last_number) values (:fy, :kind, 1)
                on conflict (fy, kind) do update set last_number = platform_invoice_series.last_number + 1
                returning last_number""",
                new MapSqlParameterSource("fy", fy).addValue("kind", kind), Integer.class);
        return n == null ? 1 : n;
    }

    public void insert(Invoice v, UUID idempotencyKey, UUID by, Instant now) {
        jdbc.update("""
                insert into platform_invoice (id, kind, number, fy, issued_on, license_id, tenant_id, original_id,
                    idempotency_key, supplier_name, supplier_address, supplier_gstin, buyer_name, buyer_address,
                    buyer_gstin, buyer_state_code, buyer_state_name, description, sac_code, gst_rate, taxable, cgst,
                    sgst, igst, total, reason, created_by, created_at)
                values (:id, :kind, :number, :fy, :on, :license, :tenant, :original, :key, :sname, :saddress, :sgstin,
                    :bname, :baddress, :bgstin, :bstate, :bstatename, :description, :sac, :rate, :taxable, :cgst,
                    :sgst, :igst, :total, :reason, :by, :at)""",
                new MapSqlParameterSource("id", v.id()).addValue("kind", v.kind()).addValue("number", v.number())
                        .addValue("fy", v.fy()).addValue("on", Date.valueOf(v.issuedOn()))
                        .addValue("license", v.licenseId()).addValue("tenant", v.tenantId(), Types.OTHER)
                        .addValue("original", v.originalId(), Types.OTHER).addValue("key", idempotencyKey)
                        .addValue("sname", v.supplierName()).addValue("saddress", v.supplierAddress())
                        .addValue("sgstin", v.supplierGstin()).addValue("bname", v.buyerName())
                        .addValue("baddress", v.buyerAddress()).addValue("bgstin", v.buyerGstin(), Types.CHAR)
                        .addValue("bstate", v.buyerStateCode()).addValue("bstatename", v.buyerStateName())
                        .addValue("description", v.description()).addValue("sac", v.sacCode())
                        .addValue("rate", v.gstRate()).addValue("taxable", v.taxable()).addValue("cgst", v.cgst())
                        .addValue("sgst", v.sgst()).addValue("igst", v.igst()).addValue("total", v.total())
                        .addValue("reason", v.reason(), Types.VARCHAR).addValue("by", by)
                        .addValue("at", Timestamp.from(now)));
    }

    public List<Invoice> byLicense(UUID licenseId) {
        return jdbc.query("select * from platform_invoice where license_id = :id order by created_at desc, id desc",
                new MapSqlParameterSource("id", licenseId), LicenseInvoiceStore::row);
    }

    public Optional<Invoice> find(UUID id) {
        return one("id", id);
    }

    public Optional<Invoice> creditFor(UUID invoiceId) {
        return one("original_id", invoiceId);
    }

    public Optional<Invoice> byIdempotencyKey(UUID key) {
        return one("idempotency_key", key);
    }

    private Optional<Invoice> one(String column, UUID value) {
        return jdbc.query("select * from platform_invoice where " + column + " = :v",
                new MapSqlParameterSource("v", value), LicenseInvoiceStore::row).stream().findFirst();
    }

    private static Invoice row(ResultSet rs, int n) throws SQLException {
        return new Invoice(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("number"),
                rs.getString("fy"), rs.getDate("issued_on").toLocalDate(), rs.getObject("license_id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getObject("original_id", UUID.class),
                rs.getString("supplier_name"), rs.getString("supplier_address"), rs.getString("supplier_gstin"),
                rs.getString("buyer_name"), rs.getString("buyer_address"), rs.getString("buyer_gstin"),
                rs.getString("buyer_state_code"), rs.getString("buyer_state_name"), rs.getString("description"),
                rs.getString("sac_code"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"),
                rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"),
                rs.getBigDecimal("total"), rs.getString("reason"));
    }
}
