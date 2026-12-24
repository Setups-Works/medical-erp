package com.setupsworks.marunthagam.modules.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Trade schemes (PRC-05, PRC-10, WHS-08) on PostgreSQL 17: add the three kinds, list with filters, change with
 * If-Match, switch off and on, the shape and overlap rules in the service and in the database, the table constraints,
 * the bill evaluation (overrides, slabs, free goods, the discount order), audit, permissions and another tenant's
 * data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class TradeSchemeIntegrationTest {

    private static final String BASE = "/api/v1/trade-schemes";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void addListChangeSwitchOffAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "tsadd", "items-terms");
        UUID para = item(owner, "Paracetamol 500", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID shop = party(owner, "Sri Medicals", true);

        String created = call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(
                json("name", "Para festival", "kind", "ITEM_PERCENT", "itemId", para, "discountPct", "5",
                        "validFrom", TODAY, "notes", " Diwali ")), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Para festival"))
                .andExpect(jsonPath("$.kind").value("ITEM_PERCENT"))
                .andExpect(jsonPath("$.itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.discountPct").value("5.00"))
                .andExpect(jsonPath("$.minSpend").doesNotExist())
                .andExpect(jsonPath("$.state").value("CURRENT"))
                .andExpect(jsonPath("$.notes").value("Diwali"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "Spend 10k", "kind",
                "VALUE_PERCENT", "minSpend", "10000", "discountPct", "4.5", "partyId", shop, "validFrom",
                TODAY.plusDays(10))), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.partyName").value("Sri Medicals"))
                .andExpect(jsonPath("$.minSpend").value("10000.00")).andExpect(jsonPath("$.state").value("UPCOMING"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "Spend 5k gift", "kind",
                "VALUE_FREE_GOODS", "minSpend", "5000", "freeItemId", amox, "freeQty", "2", "validFrom",
                TODAY.minusDays(60), "validTo", TODAY.minusDays(1))), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.freeItemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.freeQty").value("2.000")).andExpect(jsonPath("$.state").value("ENDED"));

        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Para festival"));
        call(get(BASE + "?kind=VALUE_PERCENT"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?state=CURRENT"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?state=UPCOMING"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?state=ENDED"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?partyId=" + shop), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=sri"), owner).andExpect(jsonPath("$.totalItems").value(1)); // retailer name
        call(get(BASE + "?q=paracet"), owner).andExpect(jsonPath("$.totalItems").value(1)); // medicine name
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_SEARCH_TOO_SHORT"));
        call(get(BASE + "?size=1&page=2"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(BASE + "?page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?kind=BOGUS"), owner).andExpect(status().isBadRequest());

        // Change: needs If-Match; the same values keep the version; a real change moves it.
        String change = update("Para festival", null, "7", null, null, TODAY, TODAY.plusDays(30), true, "Diwali");
        call(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON).content(change), owner)
                .andExpect(status().isPreconditionRequired());
        call(put(BASE + "/" + id).header("If-Match", "\"7\"").contentType(MediaType.APPLICATION_JSON).content(change),
                owner).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("Para festival", null, "5", null, null, TODAY, null, true, "Diwali")), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change),
                owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.discountPct").value("7.00"));
        call(put(BASE + "/" + id).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("Para festival", null, "7", null, null, TODAY, TODAY.plusDays(30), false, "Diwali")),
                owner).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("OFF"));
        call(get(BASE + "?state=OFF"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/" + id), owner).andExpect(header().string("ETag", "\"2\""));

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from audit_log where entity_type = 'TRADE_SCHEME' "
                    + "and entity_id = ?", Integer.class, id)).isEqualTo(3); // created, changed, switched off
            return null;
        });
    }

    @Test
    void fieldAndShapeRulesAreCheckedAtTheApi() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "tsrules", "items-terms");
        UUID para = item(owner, "Paracetamol 500", true);
        UUID closed = item(owner, "Closed Syrup", false);
        UUID gone = party(owner, "Old Shop", false);
        String ok = json("name", "x", "kind", "ITEM_PERCENT", "itemId", para, "discountPct", "5", "validFrom", TODAY);
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(ok), owner).andExpect(status().isCreated());

        for (String pct : new String[] { "0", "100.01", "1.234", "-1", "abc", "" }) {
            call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "p", "kind", "ITEM_PERCENT",
                    "itemId", para, "discountPct", pct, "validFrom", TODAY)), owner)
                    .andExpect(status().isBadRequest());
        }
        for (String spend : new String[] { "0", "-5", "1.234", "12345678901", "abc" }) {
            call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "s", "kind", "VALUE_PERCENT",
                    "minSpend", spend, "discountPct", "5", "validFrom", TODAY)), owner)
                    .andExpect(status().isBadRequest());
        }
        // Shape per kind.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "ITEM_PERCENT",
                "discountPct", "5", "validFrom", TODAY)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_SCHEME_SHAPE_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "ITEM_PERCENT",
                "itemId", para, "discountPct", "5", "minSpend", "100", "validFrom", TODAY)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_SCHEME_SHAPE_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "VALUE_PERCENT",
                "discountPct", "5", "validFrom", TODAY)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_AMOUNT_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "VALUE_PERCENT",
                "minSpend", "100", "validFrom", TODAY)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_DISCOUNT_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "VALUE_FREE_GOODS",
                "minSpend", "100", "freeQty", "1", "validFrom", TODAY)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_SCHEME_SHAPE_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "VALUE_FREE_GOODS",
                "minSpend", "100", "freeItemId", para, "freeQty", "0", "validFrom", TODAY)), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "VALUE_FREE_GOODS",
                "minSpend", "100", "freeItemId", para, "freeQty", "1", "discountPct", "5", "validFrom", TODAY)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_SCHEME_SHAPE_INVALID"));
        // Name, dates, notes, kind.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", " ", "kind", "ITEM_PERCENT",
                "itemId", para, "discountPct", "5", "validFrom", TODAY)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "x".repeat(81), "kind",
                "ITEM_PERCENT", "itemId", para, "discountPct", "5", "validFrom", TODAY)), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "d", "kind", "ITEM_PERCENT",
                "itemId", para, "discountPct", "5", "validFrom", TODAY, "validTo", TODAY.minusDays(1))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_DATES_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "d", "kind", "GIFT", "itemId",
                para, "discountPct", "5", "validFrom", TODAY)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "d", "kind", "ITEM_PERCENT",
                "itemId", para, "discountPct", "5", "validFrom", TODAY, "notes", "x".repeat(201))), owner)
                .andExpect(status().isBadRequest());
        // Medicine and retailer must exist and be active.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "i", "kind", "ITEM_PERCENT",
                "itemId", UUID.randomUUID(), "discountPct", "5", "validFrom", TODAY)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_ITEM_NOT_FOUND"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "i", "kind", "ITEM_PERCENT",
                "itemId", closed, "discountPct", "5", "validFrom", TODAY)), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PRICING_ITEM_INACTIVE"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "i", "kind", "VALUE_FREE_GOODS",
                "minSpend", "100", "freeItemId", closed, "freeQty", "1", "validFrom", TODAY)), owner)
                .andExpect(status().isUnprocessableEntity());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "p", "kind", "VALUE_PERCENT",
                "minSpend", "100", "discountPct", "5", "partyId", UUID.randomUUID(), "validFrom", TODAY)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_PARTY_NOT_FOUND"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "p", "kind", "VALUE_PERCENT",
                "minSpend", "100", "discountPct", "5", "partyId", gone, "validFrom", TODAY)), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PRICING_PARTY_INACTIVE"));
        call(put(BASE + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("n", null, "5", null, null, TODAY, null, true, null)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_SCHEME_NOT_FOUND"));
    }

    @Test
    void activeSchemesOfOneScopeMayNotOverlapButSlabsMay() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "tsoverlap", "items-terms");
        UUID para = item(owner, "Paracetamol 500", true);
        UUID shop = party(owner, "Sri Medicals", true);
        String first = create(owner, json("name", "a", "kind", "ITEM_PERCENT", "itemId", para, "discountPct", "5",
                "validFrom", TODAY, "validTo", TODAY.plusDays(30)));

        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "b", "kind", "ITEM_PERCENT",
                "itemId", para, "discountPct", "6", "validFrom", TODAY.plusDays(30))), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRICING_SCHEME_OVERLAP"))
                .andExpect(jsonPath("$.otherSchemeId").value(first));
        // The same medicine for one retailer is another scope (an override), and so is the day after it ends.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "c", "kind", "ITEM_PERCENT",
                "itemId", para, "partyId", shop, "discountPct", "8", "validFrom", TODAY)), owner)
                .andExpect(status().isCreated());
        String later = create(owner, json("name", "d", "kind", "ITEM_PERCENT", "itemId", para, "discountPct", "6",
                "validFrom", TODAY.plusDays(31)));
        // Slabs: different thresholds on the same scope may run together; the same threshold may not.
        create(owner, json("name", "s1", "kind", "VALUE_PERCENT", "minSpend", "5000", "discountPct", "2", "validFrom",
                TODAY));
        create(owner, json("name", "s2", "kind", "VALUE_PERCENT", "minSpend", "10000", "discountPct", "4",
                "validFrom", TODAY));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "s3", "kind", "VALUE_PERCENT",
                "minSpend", "5000.00", "discountPct", "9", "validFrom", TODAY.plusDays(3))), owner)
                .andExpect(status().isConflict());
        // Stretching the first into the later one is refused; switching it off, then on again clear of it, works.
        call(put(BASE + "/" + first).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("a", null, "5", null, null, TODAY, null, true, null)), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.otherSchemeId").value(later));
        call(put(BASE + "/" + first).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("a", null, "5", null, null, TODAY, TODAY.plusDays(30), false, null)), owner)
                .andExpect(status().isOk());
        call(put(BASE + "/" + first).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("a", null, "5", null, null, TODAY, TODAY.plusDays(30), true, null)), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CURRENT"));
        // The kind-specific fields can't be moved to the wrong shape on a change.
        call(put(BASE + "/" + first).header("If-Match", "\"2\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("a", "100", "5", null, null, TODAY, null, true, null)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_SCHEME_SHAPE_INVALID"));

        // The database refuses an overlap on its own, and holds the constraints too.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThatThrownBy(() -> rawInsert(owner, para, "ITEM_PERCENT", "5", null, TODAY.plusDays(5), true))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("overlaps");
            rawInsert(owner, para, "ITEM_PERCENT", "5", null, TODAY.plusDays(5), false); // switched off: fine
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set discount_pct = 0 where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set discount_pct = 100.5 where id = ?::uuid",
                    first)).isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set kind = 'GIFT' where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set min_spend = 10 where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class); // an item % has no threshold
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set item_id = null where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class); // an item % needs its medicine
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set valid_to = valid_from - 1 where id = "
                    + "?::uuid", first)).isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update trade_scheme set name = '  ' where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class);
            return null;
        });
    }

    @Test
    void evaluateAppliesOverridesSlabsFreeGoodsAndTheDiscountOrder() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "tseval", "items-terms");
        UUID para = item(owner, "Paracetamol 500", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID shop = party(owner, "Sri Medicals", true);
        UUID other = party(owner, "Other Medicals", true);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set discount_pct = 2.5, cash_discount_pct = 1.5 where id = ?", shop));
        String general = create(owner, json("name", "Para 5", "kind", "ITEM_PERCENT", "itemId", para, "discountPct",
                "5", "validFrom", TODAY));
        String retailer = create(owner, json("name", "Para 3 for Sri", "kind", "ITEM_PERCENT", "itemId", para,
                "partyId", shop, "discountPct", "3", "validFrom", TODAY));
        create(owner, json("name", "5k", "kind", "VALUE_PERCENT", "minSpend", "5000", "discountPct", "2", "validFrom",
                TODAY));
        String ten = create(owner, json("name", "10k", "kind", "VALUE_PERCENT", "minSpend", "10000", "discountPct", "4",
                "validFrom", TODAY));
        String gift = create(owner, json("name", "Gift", "kind", "VALUE_FREE_GOODS", "minSpend", "8000", "freeItemId",
                amox, "freeQty", "2", "validFrom", TODAY));
        create(owner, json("name", "Off", "kind", "VALUE_PERCENT", "minSpend", "1", "discountPct", "50", "validFrom",
                TODAY.plusDays(5)));

        String lines = "[{\"itemId\":\"%s\",\"amount\":\"7000.00\"},{\"itemId\":\"%s\",\"amount\":\"4000\"}]"
                .formatted(para, amox);
        // An ordinary customer: the general scheme %, the 10k slab (11000 spent), the gift (above 8000).
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(other, null, lines)), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.billSpend").value("11000.00"))
                .andExpect(jsonPath("$.lines[0].schemeId").value(general))
                .andExpect(jsonPath("$.lines[0].schemePct").value("5.00"))
                .andExpect(jsonPath("$.lines[0].retailerWise").value(false))
                .andExpect(jsonPath("$.lines[1].schemeId").doesNotExist())
                .andExpect(jsonPath("$.valueDiscount.schemeId").value(ten))
                .andExpect(jsonPath("$.valueDiscount.discountPct").value("4.00"))
                .andExpect(jsonPath("$.valueDiscount.spend").value("11000.00"))
                .andExpect(jsonPath("$.freeGoods.schemeId").value(gift))
                .andExpect(jsonPath("$.freeGoods.freeItemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.freeGoods.freeQty").value("2.000"))
                .andExpect(jsonPath("$.discountOrder").value("SCHEME_FIRST"))
                .andExpect(jsonPath("$.tradeDiscountPct").doesNotExist());
        // The retailer with its own deal: its 3 % replaces the general 5 %; its own discounts are returned.
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(shop, null, lines)), owner)
                .andExpect(jsonPath("$.lines[0].schemeId").value(retailer))
                .andExpect(jsonPath("$.lines[0].schemePct").value("3.00"))
                .andExpect(jsonPath("$.lines[0].retailerWise").value(true))
                .andExpect(jsonPath("$.tradeDiscountPct").value("2.50"))
                .andExpect(jsonPath("$.cashDiscountPct").value("1.50"));
        // No customer, a small bill, and a later date.
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, null,
                "[{\"itemId\":\"%s\",\"amount\":\"100\"}]".formatted(para))), owner)
                .andExpect(jsonPath("$.valueDiscount").doesNotExist()).andExpect(jsonPath("$.freeGoods").doesNotExist())
                .andExpect(jsonPath("$.lines[0].schemeId").value(general));
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, TODAY.plusDays(6),
                "[{\"itemId\":\"%s\",\"amount\":\"100\"}]".formatted(para))), owner)
                .andExpect(jsonPath("$.valueDiscount.discountPct").value("50.00"));
        // The tenant's order setting is returned as it stands.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, "
                        + "'pricing.discount_order', 'TRADE_FIRST', now()) on conflict (tenant_id, key) do "
                        + "update set value = 'TRADE_FIRST'", owner.tenantId()));
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, null, lines)), owner)
                .andExpect(jsonPath("$.discountOrder").value("TRADE_FIRST"));
        // Bad input.
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, null, "[]")), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, null,
                "[{\"itemId\":\"%s\",\"amount\":\"-5\"}]".formatted(para))), owner).andExpect(status().isBadRequest());
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(UUID.randomUUID(), null,
                lines)), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRICING_PARTY_NOT_FOUND"));
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "tsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "tsb", "items-terms");
        UUID paraA = item(a, "Paracetamol 500", true);
        UUID paraB = item(b, "Paracetamol 500", true);
        UUID shopA = party(a, "Sri Medicals", true);
        String schemeA = create(a, json("name", "A", "kind", "ITEM_PERCENT", "itemId", paraA, "discountPct", "5",
                "validFrom", TODAY));
        create(b, json("name", "B", "kind", "ITEM_PERCENT", "itemId", paraB, "discountPct", "5", "validFrom", TODAY));

        // Only the owner holds the permissions today (there is no wholesale manager role yet).
        String manager = staffBearer(a, "BRANCH_MANAGER");
        for (MockHttpServletRequestBuilder req : new MockHttpServletRequestBuilder[] { get(BASE),
                get(BASE + "/" + schemeA),
                post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "ITEM_PERCENT",
                        "itemId", paraA, "discountPct", "5", "validFrom", TODAY.plusDays(40))),
                put(BASE + "/" + schemeA).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                        .content(update("A", null, "5", null, null, TODAY, null, false, null)),
                post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, null,
                        "[{\"itemId\":\"%s\",\"amount\":\"1\"}]".formatted(paraA))) }) {
            mvc.perform(req.header("Authorization", manager)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());

        // Tenant B sees only its own scheme and gets 404 (never 403) for tenant A's scheme, medicine and retailer.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name")
                .value("B"));
        call(get(BASE + "/" + schemeA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRICING_SCHEME_NOT_FOUND"));
        call(put(BASE + "/" + schemeA).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("A", null, "5", null, null, TODAY, null, false, null)), b)
                .andExpect(status().isNotFound());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "ITEM_PERCENT",
                "itemId", paraA, "discountPct", "5", "validFrom", TODAY)), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRICING_ITEM_NOT_FOUND"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("name", "n", "kind", "VALUE_PERCENT",
                "minSpend", "100", "discountPct", "5", "partyId", shopA, "validFrom", TODAY)), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_PARTY_NOT_FOUND"));
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(shopA, null,
                "[{\"itemId\":\"%s\",\"amount\":\"100\"}]".formatted(paraB))), b).andExpect(status().isNotFound());
        // B's bill never picks up A's scheme, even for A's medicine id.
        call(post(BASE + "/evaluate").contentType(MediaType.APPLICATION_JSON).content(eval(null, null,
                "[{\"itemId\":\"%s\",\"amount\":\"100\"}]".formatted(paraA))), b)
                .andExpect(jsonPath("$.lines[0].schemeId").doesNotExist());
        // A's scheme is untouched.
        call(get(BASE + "/" + schemeA), a).andExpect(jsonPath("$.active").value(true));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private String create(SignedUp who, String body) throws Exception {
        String res = call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    /** A JSON object from key / value pairs (values are strings, ids and dates; null values are left out). */
    private static String json(Object... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] == null) {
                continue;
            }
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append('"').append(kv[i]).append("\":\"").append(kv[i + 1]).append('"');
        }
        return sb.append('}').toString();
    }

    private static String update(String name, String minSpend, String pct, UUID freeItem, String freeQty,
            LocalDate from, LocalDate to, boolean active, String notes) {
        String base = json("name", name, "minSpend", minSpend, "discountPct", pct, "freeItemId", freeItem, "freeQty",
                freeQty, "validFrom", from, "validTo", to, "notes", notes);
        return base.substring(0, base.length() - 1) + ",\"active\":" + active + "}";
    }

    private static String eval(UUID party, LocalDate date, String lines) {
        String head = json("partyId", party, "date", date);
        return head.substring(0, head.length() - 1) + (head.length() > 2 ? "," : "") + "\"lines\":" + lines + "}";
    }

    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, null, ?, ?, now(), now())""", id, who.tenantId(), name, active));
        return id;
    }

    private UUID party(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'RETAILER', ?, ?, now(), now())""", id, who.tenantId(), name, active));
        return id;
    }

    private void rawInsert(SignedUp who, UUID itemId, String kind, String pct, String minSpend, LocalDate from,
            boolean active) {
        jdbc.update("""
                insert into trade_scheme (id, tenant_id, name, kind, item_id, discount_pct, min_spend, valid_from,
                                          active, created_at, updated_at)
                values (?, ?, 'raw', ?, ?, ?::numeric, ?::numeric, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(),
                kind, itemId, pct, minSpend, from, active);
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
