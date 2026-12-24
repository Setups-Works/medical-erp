package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.util.UUID;
import com.setupsworks.marunthagam.common.gst.GstCalculator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Whether the firm behind a branch may collect GST (CGST Act s.10(4), s.32(1)). The answer per registration type is
 * data: {@code registration_type_rule.can_charge_tax}. RESEARCHED_ANSWERS.md R-14, R-53.
 */
@Repository
public class SellerTaxStore {

    private final NamedParameterJdbcTemplate jdbc;

    SellerTaxStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code composition}: the untaxed bill is a bill of supply of a composition dealer, not one of an unregistered firm. */
    public record SellerTax(boolean chargesTax, boolean composition) {

        /** The rate to bill: the medicine's own, or none when this firm may not collect tax. */
        public BigDecimal rate(BigDecimal of) {
            return GstCalculator.chargedRate(of, chargesTax);
        }
    }

    public SellerTax ofBranch(UUID tenantId, UUID branchId) {
        return jdbc.query("""
                select r.can_charge_tax, c.registration_type
                  from branch b
                  join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
                  join registration_type_rule r on r.code = c.registration_type
                 where b.tenant_id = :tenantId and b.id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", branchId),
                (rs, n) -> new SellerTax(rs.getBoolean("can_charge_tax"),
                        "COMPOSITION".equals(rs.getString("registration_type")) && !rs.getBoolean("can_charge_tax")))
                .stream().findFirst().orElse(new SellerTax(true, false));
    }
}
