package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code party_role_link} (PTY-25), under the RLS tenant. */
@Repository
public class PartyRoleLinkStore {

    public record Link(UUID id, UUID supplierId, String supplierName, UUID customerId, String customerName,
            String customerType, long version) {
    }

    public record PartyFacts(String partyType, String name, String gstin, boolean active, boolean merged) {
    }

    private static final String SELECT = """
            select l.id, l.supplier_id, s.name as supplier_name, l.customer_id, c.name as customer_name,
                   c.party_type as customer_type, l.version
              from party_role_link l
              join party s on s.tenant_id = l.tenant_id and s.id = l.supplier_id
              join party c on c.tenant_id = l.tenant_id and c.id = l.customer_id
             where l.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    PartyRoleLinkStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Link link(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Link(rs.getObject("id", UUID.class), rs.getObject("supplier_id", UUID.class), rs.getString("supplier_name"),
                rs.getObject("customer_id", UUID.class), rs.getString("customer_name"), rs.getString("customer_type"),
                rs.getLong("version"));
    }

    /** The link a party is in, as supplier or as customer. */
    public Optional<Link> ofParty(UUID tenantId, UUID partyId) {
        return jdbc.query(SELECT + " and (l.supplier_id = :p or l.customer_id = :p)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("p", partyId), (rs, n) -> link(rs)).stream()
                .findFirst();
    }

    public Optional<Link> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and l.id = :id", new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> link(rs)).stream().findFirst();
    }

    public Optional<PartyFacts> party(UUID tenantId, UUID id) {
        return jdbc.query("""
                select party_type, name, gstin, is_active, merged_into_id is not null as merged
                  from party where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new PartyFacts(rs.getString("party_type"), rs.getString("name"), rs.getString("gstin"),
                        rs.getBoolean("is_active"), rs.getBoolean("merged"))).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, UUID supplierId, UUID customerId, UUID by, Instant now) {
        jdbc.update("""
                insert into party_role_link (id, tenant_id, supplier_id, customer_id, created_at, created_by, updated_at,
                    updated_by) values (:id, :tenantId, :s, :c, :now, :by, :now, :by)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("s", supplierId)
                        .addValue("c", customerId).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER));
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from party_role_link where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id));
    }
}
