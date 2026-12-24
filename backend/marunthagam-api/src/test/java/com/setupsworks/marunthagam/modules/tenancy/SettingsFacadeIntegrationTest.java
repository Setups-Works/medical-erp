package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * {@link SettingsFacade} and {@link LookupLists} on PostgreSQL 17 as {@code meno_app}: defaults until a tenant saves
 * its own value, values saved through the configuration step are read back typed, one tenant's settings never leak
 * into another's, wrong keys and types fail loudly, and option lists come back active and in order.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=settings-terms"
})
@AutoConfigureMockMvc
class SettingsFacadeIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SettingsFacade settings;

    @Autowired
    private LookupLists lookups;

    @Autowired
    private AdminSql admin;

    @Test
    void defaultsThenTheTenantsOwnValuesAndNeverAnotherTenants() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "settingsa", "settings-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "settingsb", "settings-terms");

        // Defaults from setting_definition.
        assertThat(as(a, () -> settings.number("stock.near_expiry_days"))).isEqualTo(90);
        assertThat(as(a, () -> settings.flag("stock.fefo_default"))).isTrue();
        assertThat(as(a, () -> settings.option("stock.negative_policy"))).isEqualTo("BLOCK");

        mvc.perform(put("/api/v1/onboarding/configuration").header("Authorization", a.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"settings":{"stock.near_expiry_days":"60","stock.fefo_default":"false",
                                     "stock.negative_policy":"WARN"}}"""))
                .andExpect(status().isOk());

        assertThat(as(a, () -> settings.number("stock.near_expiry_days"))).isEqualTo(60);
        assertThat(as(a, () -> settings.flag("stock.fefo_default"))).isFalse();
        assertThat(as(a, () -> settings.option("stock.negative_policy"))).isEqualTo("WARN");

        // Cross-tenant: B still reads the defaults.
        assertThat(as(b, () -> settings.number("stock.near_expiry_days"))).isEqualTo(90);
        assertThat(as(b, () -> settings.flag("stock.fefo_default"))).isTrue();
        assertThat(as(b, () -> settings.option("stock.negative_policy"))).isEqualTo("BLOCK");
    }

    @Test
    void wrongKeyOrTypeIsAProgrammingError() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "settingsc", "settings-terms");

        assertThatThrownBy(() -> as(a, () -> settings.number("stock.no_such_setting")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unknown setting");
        assertThatThrownBy(() -> as(a, () -> settings.number("stock.fefo_default")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("is BOOLEAN");
        assertThatThrownBy(() -> settings.number("stock.near_expiry_days"))
                .as("no tenant in context").isInstanceOf(MarunthagamException.class);
    }

    @Test
    void aStoredValueThatNoLongerFitsIsNotUsedQuietly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "settingsd", "settings-terms");
        // As if the definition's limits changed after the value was saved.
        admin.jdbc().update("""
                insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'stock.near_expiry_days',
                '5000', now())""", a.tenantId());

        assertThatThrownBy(() -> as(a, () -> settings.number("stock.near_expiry_days")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void optionListsAreActiveAndOrdered() {
        assertThat(lookups.options("negative_stock_policy")).extracting(LookupItem::code)
                .containsExactly("BLOCK", "WARN");
        assertThat(lookups.contains("drug_schedule", "H1")).isTrue();
        assertThat(lookups.contains("drug_schedule", "Z9")).isFalse();
        assertThat(lookups.contains(null, "H1")).isFalse();
        assertThat(lookups.options("no_such_list")).isEmpty();
    }

    private static <T> T as(SignedUp who, Supplier<T> work) {
        return TenantContext.callAs(who.tenantId(), who.userId(), work);
    }
}
