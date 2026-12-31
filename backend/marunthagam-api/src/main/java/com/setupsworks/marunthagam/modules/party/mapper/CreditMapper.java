package com.setupsworks.marunthagam.modules.party.mapper;

import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.party.api.CreditCustomers;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.domain.CreditOverride;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditHistoryResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditOverrideResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditStandingResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditTermsResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(imports = TwoDecimals.class)
public interface CreditMapper {

    @Mapping(target = "customerId", source = "id")
    @Mapping(target = "creditLimit", expression = "java(TwoDecimals.text(customer.getCreditLimit()))")
    @Mapping(target = "maxOpenBills", source = "creditMaxOpenBills")
    @Mapping(target = "maxBillAgeDays", source = "creditMaxBillAgeDays")
    CreditTermsResponse toTerms(Party customer);

    /** {@code grantedByName}, {@code revokedByName}: people's names, null when unknown. */
    @Mapping(target = "status", source = "statusNow")
    @Mapping(target = "amount", expression = "java(TwoDecimals.text(credit.getAmount()))")
    @Mapping(target = "usedAmount", expression = "java(TwoDecimals.text(credit.getUsedAmount()))")
    @Mapping(target = "grantedBy", source = "grantedByName")
    @Mapping(target = "revokedBy", source = "revokedByName")
    CreditOverrideResponse toOverride(CreditOverride credit, String statusNow, String grantedByName,
            String revokedByName);

    /** {@code live}: the override that can be used now, or null. */
    default CreditStandingResponse toStanding(Party c, CustomerDues.Dues dues, List<String> warnings,
            CreditOverride live) {
        CreditRules.Effective terms = c.effectiveCredit();
        return new CreditStandingResponse(TwoDecimals.text(dues.outstanding()), TwoDecimals.text(dues.overdue()),
                TwoDecimals.text(terms.limit()), terms.days(), dues.openBills(), c.getCreditMaxOpenBills(),
                dues.oldestBillDays(), c.getCreditMaxBillAgeDays(), dues.averagePaymentDays(), warnings,
                live == null ? null : TwoDecimals.text(live.getAmount()), live == null ? null : live.getValidUntil());
    }

    /** For the credit page in reporting: the effective values and the customer's own. */
    default CreditCustomers.Customer toCreditCustomer(Party c) {
        CreditRules.Effective terms = c.effectiveCredit();
        return new CreditCustomers.Customer(c.getId(), c.getCode(), c.getName(), c.getType().name(), terms.limit(),
                terms.days(), c.getVersion(), c.getOpeningBalance(), c.getOpeningSide(), c.getCreditLimit(),
                c.getCreditDays(), terms.limitSource(), terms.daysSource(),
                c.getGroup() == null ? null : c.getGroup().getName(), c.getCreditMaxOpenBills(),
                c.getCreditMaxBillAgeDays());
    }

    CreditCustomers.LiveOverride toLive(CreditOverride credit);

    default CreditHistoryResponse toHistory(AuditHistory.Entry e) {
        Map<String, Object> was = e.before() == null ? Map.of() : e.before();
        Map<String, Object> now = e.after() == null ? Map.of() : e.after();
        String kind = now.get("kind") == null ? "TERMS_CHANGED" : String.valueOf(now.get("kind"));
        return new CreditHistoryResponse(e.id(), e.at(), e.userName(), kind, e.summary(), text(was.get("creditLimit")),
                text(now.get("creditLimit")), number(was.get("creditDays")), number(now.get("creditDays")),
                text(now.get("amount")), text(now.get("reason")), number(was.get("maxOpenBills")),
                number(now.get("maxOpenBills")), number(was.get("maxBillAgeDays")), number(now.get("maxBillAgeDays")));
    }

    private static String text(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static Integer number(Object v) {
        return v instanceof Number n ? Integer.valueOf(n.intValue()) : null;
    }
}
