package com.setupsworks.marunthagam.modules.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class AuditMaskerTest {

    @Test
    void secretsAreHiddenWhole() {
        Map<String, Object> out = AuditMasker.mask(Map.of("password", "s3cret-pass", "refresh_token", "abc",
                "tokenHash", "ff00", "apiKey", "k-1", "otp", "123456"));
        assertThat(out).allSatisfy((k, v) -> assertThat(v).isEqualTo(AuditMasker.HIDDEN));
    }

    @Test
    void contactAndIdentityNumbersKeepOnlyEnoughToRecognise() {
        Map<String, Object> out = AuditMasker.mask(Map.of("email", "priya@shop.test", "mobile", "+91 98765 43210",
                "pharmacistPhone", "044-2345678", "pan", "ABCDE1234F", "accountNo", "123"));
        assertThat(out).containsEntry("email", "p•••@shop.test")
                .containsEntry("mobile", "••••3210")
                .containsEntry("pharmacistPhone", "••••5678")
                .containsEntry("pan", "••••234F")
                .containsEntry("accountNo", "••••");
    }

    @Test
    void ordinaryValuesNestedMapsAndListsAndNullsAreHandled() {
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("legalName", "Shop Pvt Ltd");
        nested.put("contacts", List.of(Map.of("email", "a@b.test")));
        nested.put("company", Map.of("pan", "ABCDE1234F", "city", "Chennai"));
        nested.put("tradeName", null);
        Map<String, Object> out = AuditMasker.mask(nested);
        assertThat(out).containsEntry("legalName", "Shop Pvt Ltd").containsEntry("tradeName", null);
        assertThat(out.get("contacts")).isEqualTo(List.of(Map.of("email", "a•••@b.test")));
        assertThat(out.get("company")).isEqualTo(Map.of("pan", "••••234F", "city", "Chennai"));
        assertThat(AuditMasker.mask(null)).isNull();
    }

    @Test
    void anOddEmailIsHiddenRatherThanShown() {
        assertThat(AuditMasker.mask(Map.of("email", "not-an-email"))).containsEntry("email", AuditMasker.HIDDEN);
    }
}
