package com.setupsworks.marunthagam.modules.party.repository;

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

/**
 * Write and read side of the master fields and child rows that the Add supplier / Add customer pages create
 * (V202612072000): the party row with its new columns, contacts, addresses, licences, the party code counter and the
 * GST registration types. Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 */
@Repository
public class PartyMasterStore {

    private final NamedParameterJdbcTemplate jdbc;

    PartyMasterStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code gstinRule}: REQUIRED, OPTIONAL or NOT_ALLOWED. {@code inputCredit} null = not confirmed. */
    public record RegistrationType(String code, String label, String gstinRule, Boolean inputCredit) {
    }

    public record NewParty(String partyType, String kind, String code, String name, String printName,
            String registrationType, String gstin, String stateCode, String phone, String rateMode,
            Integer creditDays, BigDecimal creditLimit) {
    }

    public record NewContact(String type, String person, String designation, String email, String mobile,
            String officeNo) {
    }

    public record NewAddress(String type, String name, String line1, String line2, String pincode, String stateCode,
            String district, String city) {
    }

    public record NewLicence(String kind, String form, String number, LocalDate validFrom, LocalDate validTo) {
    }

    /** What the detail pages show of the new fields. Null columns of older rows stay null. */
    public record Master(String kind, String registrationType, String rateMode, BigDecimal creditLimit, String gstStatus,
            String gstLegalName, java.time.Instant gstCheckedAt) {
    }

    public record ContactRow(UUID id, String type, String person, String designation, String email, String mobile,
            String officeNo) {
    }

    public record AddressRow(UUID id, String type, String name, String line1, String line2, String pincode,
            String stateCode, String district, String city) {
    }

    public record LicenceRow(UUID id, String kind, String form, String number, LocalDate validFrom, LocalDate validTo,
            boolean hasScan) {
    }

    // ---------------------------------------------------------------- registration types

    public List<RegistrationType> registrationTypes() {
        return jdbc.query("select code, label, gstin_rule, input_credit from party_registration_type "
                + "where active order by sort_order", new MapSqlParameterSource(),
                (rs, n) -> new RegistrationType(rs.getString("code"), rs.getString("label"),
                        rs.getString("gstin_rule"), (Boolean) rs.getObject("input_credit")));
    }

    public Optional<RegistrationType> registrationType(String code) {
        return registrationTypes().stream().filter(r -> r.code().equals(code)).findFirst();
    }

    // ---------------------------------------------------------------- party code counter

    /**
     * Takes the next automatic code of a party type: {@code PREFIX-000001}. One atomic upsert, so two requests never
     * get the same number; it runs in the creating transaction, so a failed save gives the number back. The prefix of
     * a first-time tenant comes from the {@code party_code_prefix} option list. Empty when the type has no prefix.
     */
    public Optional<String> nextCode(UUID tenantId, String partyType, UUID userId, Instant now) {
        return jdbc.query("""
                insert into party_code_series (tenant_id, party_type, prefix, next_value, created_at, created_by,
                                               updated_at, updated_by)
                select :tenantId, :type, o.label, 2, :now, :userId, :now, :userId
                  from lookup_option o where o.list_code = 'party_code_prefix' and o.code = :type
                on conflict (tenant_id, party_type) do update
                   set next_value = party_code_series.next_value + 1, updated_at = :now, updated_by = :userId,
                       version = party_code_series.version + 1
                returning prefix || '-' || lpad((next_value - 1)::text, padding, '0') as code""",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("type", partyType)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId),
                (rs, n) -> rs.getString("code")).stream().findFirst();
    }

    // ---------------------------------------------------------------- inserts

    public UUID insertParty(UUID tenantId, NewParty p, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into party (id, tenant_id, party_type, party_kind, code, name, print_name, registration_type,
                                   gstin, state_code, phone, rate_mode, credit_days, credit_limit, is_active,
                                   created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :type, :kind, :code, :name, :printName, :registration, :gstin, :stateCode,
                        :phone, :rateMode, :creditDays, :creditLimit, true, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("type", p.partyType())
                        .addValue("kind", p.kind()).addValue("code", p.code()).addValue("name", p.name())
                        .addValue("printName", p.printName()).addValue("registration", p.registrationType())
                        .addValue("gstin", p.gstin()).addValue("stateCode", p.stateCode())
                        .addValue("phone", p.phone()).addValue("rateMode", p.rateMode())
                        .addValue("creditDays", p.creditDays()).addValue("creditLimit", p.creditLimit())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void insertContact(UUID tenantId, UUID partyId, NewContact c, UUID userId, Instant now) {
        jdbc.update("""
                insert into party_contact (id, tenant_id, party_id, contact_type, person, designation, email, mobile,
                                           office_no, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :type, :person, :designation, :email, :mobile, :officeNo, :now,
                        :userId, :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("partyId", partyId)
                        .addValue("type", c.type()).addValue("person", c.person())
                        .addValue("designation", c.designation()).addValue("email", c.email())
                        .addValue("mobile", c.mobile()).addValue("officeNo", c.officeNo())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void insertAddress(UUID tenantId, UUID partyId, NewAddress a, UUID userId, Instant now) {
        jdbc.update("""
                insert into party_address (id, tenant_id, party_id, address_type, name, line1, line2, pincode,
                                           state_code, district, city, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :type, :name, :line1, :line2, :pincode, :stateCode, :district,
                        :city, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("partyId", partyId)
                        .addValue("type", a.type()).addValue("name", a.name()).addValue("line1", a.line1())
                        .addValue("line2", a.line2()).addValue("pincode", a.pincode())
                        .addValue("stateCode", a.stateCode()).addValue("district", a.district())
                        .addValue("city", a.city()).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void insertLicence(UUID tenantId, UUID partyId, NewLicence l, UUID userId, Instant now) {
        jdbc.update("""
                insert into party_licence (id, tenant_id, party_id, kind, form, number, valid_from, valid_to,
                                           created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :kind, :form, :number, :validFrom, :validTo, :now, :userId, :now,
                        :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("partyId", partyId)
                        .addValue("kind", l.kind()).addValue("form", l.form()).addValue("number", l.number())
                        .addValue("validFrom", l.validFrom() == null ? null : Date.valueOf(l.validFrom()))
                        .addValue("validTo", Date.valueOf(l.validTo())).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    // ---------------------------------------------------------------- changes from the counter (POS-31)

    /** False when someone else changed the party meanwhile. {@code stateCode} null keeps the state. */
    public boolean changeContact(UUID tenantId, UUID id, String name, String mobile, String stateCode, long version,
            UUID userId, Instant now) {
        return jdbc.update("""
                update party set name = :name, phone = :mobile, state_code = coalesce(:state, state_code),
                                 updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", name)
                        .addValue("mobile", mobile).addValue("state", stateCode, java.sql.Types.VARCHAR)
                        .addValue("version", version).addValue("now", Timestamp.from(now)).addValue("userId", userId)) == 1;
    }

    /** The primary contact follows the customer's own name; another person's name on it stays. */
    public void savePrimaryContact(UUID tenantId, UUID partyId, String oldName, String name, String mobile, UUID userId,
            Instant now) {
        String person = name.length() > 100 ? name.substring(0, 100) : name;
        int changed = jdbc.update("""
                update party_contact set mobile = :mobile,
                       person = case when person = left(:oldName, 100) then :person else person end,
                       updated_at = :now, updated_by = :userId
                 where tenant_id = :tenantId and party_id = :partyId and contact_type = 'PRIMARY'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("mobile", mobile)
                        .addValue("oldName", oldName).addValue("person", person).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        if (changed == 0) {
            insertContact(tenantId, partyId, new NewContact("PRIMARY", person, null, null, mobile, null), userId, now);
        }
    }

    public void saveBillingAddress(UUID tenantId, UUID partyId, NewAddress a, UUID userId, Instant now) {
        int changed = jdbc.update("""
                update party_address set line1 = :line1, line2 = :line2, pincode = :pincode, state_code = :stateCode,
                       district = :district, city = :city, updated_at = :now, updated_by = :userId
                 where tenant_id = :tenantId and party_id = :partyId and address_type = 'BILLING'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("line1", a.line1())
                        .addValue("line2", a.line2()).addValue("pincode", a.pincode()).addValue("stateCode", a.stateCode())
                        .addValue("district", a.district()).addValue("city", a.city())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        if (changed == 0) {
            insertAddress(tenantId, partyId, a, userId, now);
        }
    }

    // ---------------------------------------------------------------- reads for the detail pages

    /** What the GST portal said at creation, stored read-only with the party (PTY-15). */
    public record GstFacts(String status, String legalName, java.time.LocalDate cancelledOn, java.time.Instant checkedAt,
            String source) {
    }

    public void saveGstFacts(UUID tenantId, UUID partyId, GstFacts f) {
        jdbc.update("""
                update party set gst_status = :status, gst_legal_name = :legal, gst_cancelled_on = :cancelled,
                       gst_checked_at = :checked, gst_source = :source where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("status", f.status())
                        .addValue("legal", f.legalName(), java.sql.Types.VARCHAR)
                        .addValue("cancelled", f.cancelledOn() == null ? null : java.sql.Date.valueOf(f.cancelledOn()),
                                java.sql.Types.DATE)
                        .addValue("checked", java.sql.Timestamp.from(f.checkedAt()))
                        .addValue("source", f.source(), java.sql.Types.VARCHAR));
    }

    public Master master(UUID tenantId, UUID partyId) {
        return jdbc.query("select party_kind, registration_type, rate_mode, credit_limit, gst_status, gst_legal_name, "
                + "gst_checked_at from party where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new Master(rs.getString("party_kind"), rs.getString("registration_type"),
                        rs.getString("rate_mode"), rs.getBigDecimal("credit_limit"), rs.getString("gst_status"),
                        rs.getString("gst_legal_name"),
                        rs.getTimestamp("gst_checked_at") == null ? null : rs.getTimestamp("gst_checked_at").toInstant()))
                .stream().findFirst().orElse(new Master(null, null, null, null, null, null, null));
    }

    public List<ContactRow> contacts(UUID tenantId, UUID partyId) {
        // The primary contact first, then in the order they were added (UUIDv7 ids are time-ordered).
        return jdbc.query("select id, contact_type, person, designation, email, mobile, office_no from party_contact "
                + "where tenant_id = :tenantId and party_id = :id order by (contact_type = 'PRIMARY') desc, id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new ContactRow(rs.getObject("id", UUID.class), rs.getString("contact_type"),
                        rs.getString("person"), rs.getString("designation"), rs.getString("email"),
                        rs.getString("mobile"), rs.getString("office_no")));
    }

    public List<AddressRow> addresses(UUID tenantId, UUID partyId) {
        return jdbc.query("select id, address_type, name, line1, line2, pincode, state_code, district, city "
                + "from party_address where tenant_id = :tenantId and party_id = :id "
                + "order by (address_type = 'BILLING') desc, id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new AddressRow(rs.getObject("id", UUID.class), rs.getString("address_type"),
                        rs.getString("name"), rs.getString("line1"), rs.getString("line2"), rs.getString("pincode"),
                        rs.getString("state_code"), rs.getString("district"), rs.getString("city")));
    }

    public List<LicenceRow> licences(UUID tenantId, UUID partyId) {
        return jdbc.query("select id, kind, form, number, valid_from, valid_to, scan_file_id is not null as has_scan from party_licence "
                + "where tenant_id = :tenantId and party_id = :id order by kind, valid_to, id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new LicenceRow(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("form"),
                        rs.getString("number"),
                        rs.getDate("valid_from") == null ? null : rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to").toLocalDate(), rs.getBoolean("has_scan")));
    }
}
