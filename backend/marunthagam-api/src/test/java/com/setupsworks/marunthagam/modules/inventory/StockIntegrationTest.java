package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
 * Stock overview (/inventory/stock, INV-10 + RPT-04) and the Inventory dashboard tiles on PostgreSQL 17: per-medicine
 * sums, filters, paging, totals, batch-wise stock, movement history, the insert-only ledger, database constraints,
 * permissions and another tenant's data. Nothing posts stock yet, so rows are inserted directly. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockIntegrationTest {

    private static final String BASE = "/api/v1/stock";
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

    private record Shop(UUID company, UUID branch, UUID branch2) {
    }

    /** One tenant's stock: Amoxicillin over 3 batches in 2 branches, Paracetamol, Zinc with nothing on hand. */
    private record Stock(Shop shop, UUID amox, UUID para, UUID zinc, UUID cetirizine, UUID amoxFresh, UUID amoxNear,
            UUID amoxExpired, UUID paraBatch) {
    }

    @Test
    void listSumsBatchesPerMedicineWithFiltersAndTotals() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stocklist", "items-terms");
        Stock s = stock(owner);

        call(get(BASE), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.totals.itemCount").value(3))
                .andExpect(jsonPath("$.totals.totalValue").value("108.3333"))
                .andExpect(jsonPath("$.totals.totalQty").value("19.0000"))
                .andExpect(jsonPath("$.items[0].itemId").value(s.amox().toString()))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].itemCode").value("AMX250"))
                .andExpect(jsonPath("$.items[0].onHandQty").value("16.0000"))
                .andExpect(jsonPath("$.items[0].batchCount").value(3))
                .andExpect(jsonPath("$.items[0].stockValue").value("105.0000"))
                .andExpect(jsonPath("$.items[0].earliestExpiry").value(TODAY.minusDays(5).toString()))
                .andExpect(jsonPath("$.items[0].hasExpired").value(true))
                .andExpect(jsonPath("$.items[0].hasNearExpiry").value(true))
                .andExpect(jsonPath("$.items[1].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.items[1].itemCode").doesNotExist())
                .andExpect(jsonPath("$.items[1].onHandQty").value("3.0000"))
                .andExpect(jsonPath("$.items[1].stockValue").value("3.3333"))
                .andExpect(jsonPath("$.items[1].hasExpired").value(false))
                .andExpect(jsonPath("$.items[1].hasNearExpiry").value(false))
                // On hand 0: listed under ALL, with no earliest expiry (no batch with stock).
                .andExpect(jsonPath("$.items[2].itemName").value("Zinc 20"))
                .andExpect(jsonPath("$.items[2].onHandQty").value("0.0000"))
                .andExpect(jsonPath("$.items[2].batchCount").value(0))
                .andExpect(jsonPath("$.items[2].earliestExpiry").doesNotExist());

        call(get(BASE + "?view=IN_STOCK"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totals.totalValue").value("108.3333"));
        call(get(BASE + "?view=NEAR_EXPIRY"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(s.amox().toString()));
        call(get(BASE + "?view=EXPIRED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(s.amox().toString()));

        // One branch: only the batches held there count.
        call(get(BASE + "?branchId=" + s.shop().branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].onHandQty").value("2.0000"))
                .andExpect(jsonPath("$.items[0].stockValue").value("5.0000"))
                .andExpect(jsonPath("$.items[0].batchCount").value(1))
                .andExpect(jsonPath("$.totals.totalValue").value("5.0000"));
        call(get(BASE + "?branchId=" + s.shop().branch() + "&view=EXPIRED"), owner)
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totals.totalValue").value("0.0000"));

        // Search by name or code (2+ characters).
        call(get(BASE + "?q=para"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Paracetamol 500"));
        call(get(BASE + "?q=amx"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // literal %%, not a wildcard
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));

        // Paging: sorted by name, totals still cover the whole set.
        call(get(BASE + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.totals.itemCount").value(3))
                .andExpect(jsonPath("$.totals.totalValue").value("108.3333"));
        call(get(BASE + "?size=1&page=9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?view=BOGUS"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        // A medicine with no batch never appears.
        call(get(BASE + "?q=cetirizine"), owner).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void aTenantWithNoStockGetsAnEmptyListWithZeroTotals() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stockempty", "items-terms");
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.totals.totalValue").value("0.0000"))
                .andExpect(jsonPath("$.totals.totalQty").value("0.0000"))
                .andExpect(jsonPath("$.totals.itemCount").value(0));
    }

    @Test
    void batchesOfOneMedicineEarliestExpiryFirstWithValueAndExpiryState() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stockbatches", "items-terms");
        Stock s = stock(owner);

        call(get(BASE + "/items/" + s.amox() + "/batches"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.item.name").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.item.code").value("AMX250"))
                .andExpect(jsonPath("$.batches.length()").value(3))
                .andExpect(jsonPath("$.batches[0].batchNo").value("AMX-EXP"))
                .andExpect(jsonPath("$.batches[0].expiryState").value("EXPIRED"))
                .andExpect(jsonPath("$.batches[0].daysToExpiry").value(-5))
                .andExpect(jsonPath("$.batches[0].qty").value("2.0000"))
                .andExpect(jsonPath("$.batches[0].landedCost").value("2.5000"))
                .andExpect(jsonPath("$.batches[0].value").value("5.0000"))
                .andExpect(jsonPath("$.batches[0].branchName").value("Second shop"))
                .andExpect(jsonPath("$.batches[1].batchNo").value("AMX-NEAR"))
                .andExpect(jsonPath("$.batches[1].expiryState").value("NEAR_EXPIRY"))
                .andExpect(jsonPath("$.batches[1].landedCost").doesNotExist())
                .andExpect(jsonPath("$.batches[1].purchaseRate").value("5.0000"))
                .andExpect(jsonPath("$.batches[1].value").value("20.0000")) // falls back to the purchase rate
                .andExpect(jsonPath("$.batches[2].batchNo").value("AMX-FRESH"))
                .andExpect(jsonPath("$.batches[2].expiryState").value("OK"))
                .andExpect(jsonPath("$.batches[2].mrp").value("20.0000"))
                .andExpect(jsonPath("$.batches[2].ptr").value("11.0000"))
                .andExpect(jsonPath("$.batches[2].landedCost").value("8.0000"))
                .andExpect(jsonPath("$.batches[2].value").value("80.0000"))
                .andExpect(jsonPath("$.batches[2].status").value("ACTIVE"))
                .andExpect(jsonPath("$.batches[2].mfgDate").value(TODAY.minusDays(60).toString()));
        call(get(BASE + "/items/" + s.amox() + "/batches?branchId=" + s.shop().branch2()), owner)
                .andExpect(jsonPath("$.batches.length()").value(1));
        // Empty batches are hidden unless asked for.
        call(get(BASE + "/items/" + s.zinc() + "/batches"), owner).andExpect(jsonPath("$.batches.length()").value(0));
        call(get(BASE + "/items/" + s.zinc() + "/batches?includeEmpty=true"), owner)
                .andExpect(jsonPath("$.batches.length()").value(1)).andExpect(jsonPath("$.batches[0].qty").value("0.0000"))
                .andExpect(jsonPath("$.batches[0].value").value("0.0000"));
        call(get(BASE + "/items/" + s.cetirizine() + "/batches"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.batches.length()").value(0));
        call(get(BASE + "/items/" + UUID.randomUUID() + "/batches"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        call(get(BASE + "/items/" + s.amox() + "/batches?branchId=" + UUID.randomUUID()), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
    }

    @Test
    void batchStockListsEveryBatchEarliestExpiryFirstWithFiltersAndTotals() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "batchstock", "items-terms");
        Stock s = stock(owner);
        String url = BASE + "/batches";

        // Every batch, also ZINC-1 with nothing on hand; earliest expiry first.
        call(get(url), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.totals.batchCount").value(5))
                .andExpect(jsonPath("$.totals.totalValue").value("108.3333"))
                .andExpect(jsonPath("$.totals.totalQty").value("19.0000"))
                .andExpect(jsonPath("$.items[0].batchNo").value("AMX-EXP"))
                .andExpect(jsonPath("$.items[0].id").value(s.amoxExpired().toString()))
                .andExpect(jsonPath("$.items[0].itemId").value(s.amox().toString()))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].itemCode").value("AMX250"))
                .andExpect(jsonPath("$.items[0].branchId").value(s.shop().branch2().toString()))
                .andExpect(jsonPath("$.items[0].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[0].expiryState").value("EXPIRED"))
                .andExpect(jsonPath("$.items[0].daysToExpiry").value(-5))
                .andExpect(jsonPath("$.items[0].qty").value("2.0000"))
                .andExpect(jsonPath("$.items[0].value").value("5.0000"))
                .andExpect(jsonPath("$.items[1].batchNo").value("AMX-NEAR"))
                .andExpect(jsonPath("$.items[1].expiryState").value("NEAR_EXPIRY"))
                .andExpect(jsonPath("$.items[1].landedCost").doesNotExist())
                .andExpect(jsonPath("$.items[1].value").value("20.0000"))
                .andExpect(jsonPath("$.items[2].batchNo").value("ZINC-1"))
                .andExpect(jsonPath("$.items[2].qty").value("0.0000"))
                .andExpect(jsonPath("$.items[3].batchNo").value("AMX-FRESH"))
                .andExpect(jsonPath("$.items[3].mfgDate").value(TODAY.minusDays(60).toString()))
                .andExpect(jsonPath("$.items[3].mrp").value("20.0000"))
                .andExpect(jsonPath("$.items[3].ptr").value("11.0000"))
                .andExpect(jsonPath("$.items[3].landedCost").value("8.0000"))
                .andExpect(jsonPath("$.items[3].purchaseRate").value("9.0000"))
                .andExpect(jsonPath("$.items[3].status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[4].batchNo").value("PARA-1"))
                .andExpect(jsonPath("$.items[4].itemCode").doesNotExist());

        call(get(url + "?view=IN_STOCK"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(url + "?view=NEAR_EXPIRY"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchNo").value("AMX-NEAR"));
        call(get(url + "?view=EXPIRED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.totals.totalValue").value("5.0000"));
        call(get(url + "?branchId=" + s.shop().branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchNo").value("AMX-EXP"));
        // Search by medicine name, code or batch no.
        call(get(url + "?q=para"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(url + "?q=amx250"), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(url + "?q=zinc-1"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(url + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(url + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        // Status filter: block one batch.
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update batch set status = 'BLOCKED' where id = ?", s.paraBatch()));
        call(get(url + "?status=BLOCKED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].status").value("BLOCKED"));
        call(get(url + "?status=ACTIVE"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(url + "?status=LOST"), owner).andExpect(status().isBadRequest());
        // Paging: totals still cover the whole set.
        call(get(url + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].batchNo").value("ZINC-1"))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.totals.totalValue").value("108.3333"));
        call(get(url + "?page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(get(url + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(url + "?view=BOGUS"), owner).andExpect(status().isBadRequest());
        call(get(url + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));

        // The branch filter source lists the tenant's branches by name.
        call(get(BASE + "/branches"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Main shop"))
                .andExpect(jsonPath("$[0].code").value("MAIN"))
                .andExpect(jsonPath("$[1].id").value(s.shop().branch2().toString()));
    }

    @Test
    void movementsLatestFirstWithPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stockmoves", "items-terms");
        Stock s = stock(owner);
        UUID doc = Uuids.v7();
        movement(owner, s.shop().branch(), s.amoxFresh(), "12", "PURCHASE", "PURCHASE_INVOICE", doc, 3);
        movement(owner, s.shop().branch(), s.amoxFresh(), "-2", "SALE", "SALES_INVOICE", Uuids.v7(), 2);
        movement(owner, s.shop().branch(), s.amoxNear(), "4", "OPENING", null, null, 1);
        movement(owner, s.shop().branch(), s.amoxNear(), "-1", "ADJUSTMENT", null, null, 0);
        movement(owner, s.shop().branch(), s.paraBatch(), "3", "OPENING", null, null, 0);

        call(get(BASE + "/items/" + s.amox() + "/movements"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.item.name").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.items[0].movementType").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.items[0].qtyChange").value("-1.0000"))
                .andExpect(jsonPath("$.items[0].batchNo").value("AMX-NEAR"))
                .andExpect(jsonPath("$.items[0].sourceType").doesNotExist())
                .andExpect(jsonPath("$.items[1].movementType").value("OPENING"))
                .andExpect(jsonPath("$.items[2].movementType").value("SALE"))
                .andExpect(jsonPath("$.items[2].sourceType").value("SALES_INVOICE"))
                .andExpect(jsonPath("$.items[3].movementType").value("PURCHASE"))
                .andExpect(jsonPath("$.items[3].qtyChange").value("12.0000"))
                .andExpect(jsonPath("$.items[3].sourceId").value(doc.toString()))
                .andExpect(jsonPath("$.items[3].branchId").value(s.shop().branch().toString()));
        call(get(BASE + "/items/" + s.amox() + "/movements?size=3&page=1"), owner)
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].movementType").value("PURCHASE"));
        call(get(BASE + "/items/" + s.amox() + "/movements?page=7"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "/items/" + s.amox() + "/movements?branchId=" + s.shop().branch2()), owner)
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/items/" + s.amox() + "/movements?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/items/" + s.cetirizine() + "/movements"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/items/" + UUID.randomUUID() + "/movements"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
    }

    @Test
    void dashboardTilesAreRealWithDataAndZeroWithout() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stockdash", "items-terms");
        SignedUp empty = CrossTenantSupport.signUp(mvc, "stockdashempty", "items-terms");
        stock(owner);

        // Stock value 108.3333; batches with stock near expiry: AMX-NEAR; expired: AMX-EXP (ZINC-1 has no stock).
        call(get("/api/v1/dashboard/inventory"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[0].key").value("STOCK_VALUE"))
                .andExpect(jsonPath("$.tiles[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[0].value").value("108.3333"))
                .andExpect(jsonPath("$.tiles[0].reason").doesNotExist())
                .andExpect(jsonPath("$.tiles[1].key").value("LOW_STOCK")) // real since INV-06; no levels set here
                .andExpect(jsonPath("$.tiles[1].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[1].value").value("0"))
                .andExpect(jsonPath("$.tiles[2].key").value("NEAR_EXPIRY"))
                .andExpect(jsonPath("$.tiles[2].value").value("1"))
                .andExpect(jsonPath("$.tiles[3].key").value("EXPIRED"))
                .andExpect(jsonPath("$.tiles[3].value").value("1"))
                .andExpect(jsonPath("$.tiles[4].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[5].status").value("AVAILABLE"));
        // Another tenant's stock never leaks in: a tenant with none shows a genuine zero.
        call(get("/api/v1/dashboard/inventory"), empty).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[0].value").value("0.0000"))
                .andExpect(jsonPath("$.tiles[2].value").value("0"))
                .andExpect(jsonPath("$.tiles[3].value").value("0"));
    }

    @Test
    void theLedgerIsInsertOnlyAndTheTablesRefuseBadRows() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stockledger", "items-terms");
        Stock s = stock(owner);
        UUID movementId = movement(owner, s.shop().branch(), s.amoxFresh(), "5", "PURCHASE", null, null, 1);

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThatThrownBy(() -> jdbc.update("update inventory_movement set qty_change = 9 where id = ?", movementId))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("insert-only");
            assertThatThrownBy(() -> jdbc.update("delete from inventory_movement where id = ?", movementId))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("insert-only");
            assertThat(jdbc.queryForObject("select count(*) from inventory_movement where id = ?", Integer.class,
                    movementId)).isEqualTo(1);
            return null;
        });
        // Zero change, unknown type, negative stock, expiry before manufacture, unknown status, half a source.
        assertRefused(owner, "insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, "
                + "movement_type, occurred_at, created_at) values (?, ?, ?, ?, 0, 'PURCHASE', now(), now())", s);
        assertRefused(owner, "insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, "
                + "movement_type, occurred_at, created_at) values (?, ?, ?, ?, 1, 'GIFT', now(), now())", s);
        assertRefused(owner, "insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, "
                + "movement_type, source_type, occurred_at, created_at) values (?, ?, ?, ?, 1, 'PURCHASE', 'X', now(), now())",
                s);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThatThrownBy(() -> jdbc.update("update stock_balance set qty = -1 where batch_id = ?", s.amoxFresh()))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update batch set status = 'LOST' where id = ?", s.amoxFresh()))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update batch set mfg_date = expiry_date + 1 where id = ?", s.amoxFresh()))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update batch set mrp = -1 where id = ?", s.amoxFresh()))
                    .isInstanceOf(DataAccessException.class);
            // The same batch twice (same item, batch no, expiry, MRP, branch) is refused.
            assertThatThrownBy(() -> batchRow(owner, s.shop().branch(), s.amox(), "AMX-FRESH",
                    TODAY.plusDays(400), "20", "8", "10", "ACTIVE"))
                    .isInstanceOf(DataAccessException.class);
            return null;
        });
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "stocka", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "stockb", "items-terms");
        Stock sa = stock(a);
        Stock sb = stock(b);

        // Who may see stock: OW BM IM and the pharmacist. Not the billing operator.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(3));
            mvc.perform(get(BASE + "/items/" + sa.amox() + "/batches").header("Authorization", bearer))
                    .andExpect(status().isOk());
            mvc.perform(get(BASE + "/batches").header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(5));
        }
        String billing = staffBearer(a, "BILLING_OPERATOR");
        for (String url : new String[] { BASE, BASE + "/items/" + sa.amox() + "/batches",
                BASE + "/items/" + sa.amox() + "/movements", BASE + "/batches", BASE + "/branches" }) {
            mvc.perform(get(url).header("Authorization", billing)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(url)).andExpect(status().isUnauthorized());
        }

        // Tenant B sees only its own stock and gets 404 (never 403) for tenant A's medicine and branch.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.items[0].itemId")
                .value(sb.amox().toString())).andExpect(jsonPath("$.totals.totalValue").value("108.3333"));
        call(get(BASE + "/items/" + sa.amox() + "/batches"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        call(get(BASE + "/items/" + sa.amox() + "/movements"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        call(get(BASE + "?branchId=" + sa.shop().branch()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(BASE + "/items/" + sb.amox() + "/batches?branchId=" + sa.shop().branch()), b)
                .andExpect(status().isNotFound());
        // Batch stock and the branch list show B's own only; A's branch is not found.
        call(get(BASE + "/batches"), b).andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.items[0].id").value(sb.amoxExpired().toString()));
        call(get(BASE + "/batches?branchId=" + sa.shop().branch()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(BASE + "/batches?q=amx-fresh"), b).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(sb.amoxFresh().toString()));
        call(get(BASE + "/branches"), b).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(sb.shop().branch().toString()));
        // Searching for A's medicine by name finds B's own only.
        call(get(BASE + "?q=paracetamol"), b).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(sb.para().toString()));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void assertRefused(SignedUp who, String sql, Stock s) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            assertThatThrownBy(() -> jdbc.update(sql, Uuids.v7(), who.tenantId(), s.shop().branch(), s.amoxFresh()))
                    .isInstanceOf(DataAccessException.class);
            return null;
        });
    }

    /**
     * Amoxicillin (AMX250): AMX-FRESH 10 x landed 8 in branch 1, AMX-NEAR 4 x purchase rate 5 (no landed cost) in
     * branch 1, AMX-EXP 2 x landed 2.5 in branch 2 (expired). Paracetamol 3 x 1.1111. Zinc has a batch with 0 on hand.
     * Cetirizine has no batch. Value 80 + 20 + 5 + 3.3333 = 108.3333; qty 19.
     */
    private Stock stock(SignedUp who) {
        Shop shop = shop(who);
        UUID amox = item(who, "Amoxicillin 250", "AMX250");
        UUID para = item(who, "Paracetamol 500", null);
        UUID zinc = item(who, "Zinc 20", null);
        UUID cetirizine = item(who, "Cetirizine 10", null);
        UUID fresh = batchRow(who, shop.branch(), amox, "AMX-FRESH", TODAY.plusDays(400), "20", "8", "9", "ACTIVE");
        balance(who, shop.branch(), fresh, "10");
        UUID near = batchRow(who, shop.branch(), amox, "AMX-NEAR", TODAY.plusDays(10), "20", null, "5", "ACTIVE");
        balance(who, shop.branch(), near, "4");
        UUID expired = batchRow(who, shop.branch2(), amox, "AMX-EXP", TODAY.minusDays(5), "20", "2.5", "3", "ACTIVE");
        balance(who, shop.branch2(), expired, "2");
        UUID paraBatch = batchRow(who, shop.branch(), para, "PARA-1", TODAY.plusDays(500), "3", "1.1111", "1", "ACTIVE");
        balance(who, shop.branch(), paraBatch, "3");
        UUID zincBatch = batchRow(who, shop.branch(), zinc, "ZINC-1", TODAY.plusDays(300), "9", "4", "4", "ACTIVE");
        balance(who, shop.branch(), zincBatch, "0");
        return new Stock(shop, amox, para, zinc, cetirizine, fresh, near, expired, paraBatch);
    }

    private Shop shop(SignedUp who) {
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", shop.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch(), who.tenantId(), shop.company());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch2(), who.tenantId(), shop.company());
            return null;
        });
        return shop;
    }

    private UUID item(SignedUp who, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    private UUID batchRow(SignedUp who, UUID branch, UUID item, String batchNo, LocalDate expiry, String mrp,
            String landed, String purchase, String status) {
        UUID id = Uuids.v7();
        LocalDate mfg = batchNo.equals("AMX-FRESH") ? TODAY.minusDays(60) : null;
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, mfg_date, expiry_date, mrp, ptr,
                                   purchase_rate, landed_cost, status, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?, now(), now())""",
                id, who.tenantId(), branch, item, batchNo, mfg, expiry, mrp,
                batchNo.equals("AMX-FRESH") ? "11" : null, purchase, landed, status));
        return id;
    }

    private void balance(SignedUp who, UUID branch, UUID batch, String qty) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                values (?, ?, ?, ?::numeric, now(), now())""", batch, who.tenantId(), branch, qty));
    }

    private UUID movement(SignedUp who, UUID branch, UUID batch, String qty, String type, String sourceType,
            UUID sourceId, int daysAgo) {
        UUID id = Uuids.v7();
        Timestamp at = Timestamp.from(Instant.now().minus(daysAgo, ChronoUnit.DAYS));
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                    source_type, source_id, occurred_at, created_at)
                values (?, ?, ?, ?, ?::numeric, ?, ?, ?, ?, now())""", id, who.tenantId(), branch, batch, qty, type,
                sourceType, sourceId, at));
        return id;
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
