package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Add medicine (/masters/items/new, CAT-01 to CAT-04, CAT-14, CAT-25) and the barcode master (/masters/barcodes) on
 * PostgreSQL 17: the whole create in one transaction, GST from the HSN mapping or a non-pharma medicine's own rate, units
 * and their conversion, barcode kinds and GS1 check digits, own-label generation, duplicates, the audit trail, the
 * database constraints, permissions and cross-tenant isolation. Synthetic data only; the rate numbers are arbitrary.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.catalog.barcode.max-per-item=4"
})
@AutoConfigureMockMvc
class ItemAddIntegrationTest {

    private static final String ITEMS = "/api/v1/items";
    private static final String BARCODES = "/api/v1/barcodes";
    private static final String EAN_A = "4006381333931";
    private static final String EAN_B = "96385074";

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

    /** What the owner's masters hold in these tests. */
    private record Masters(UUID strip, UUID tablet, UUID box, UUID category, UUID therapeuticClass, UUID storage,
            UUID rate12, UUID rate18) {
    }

    @Test
    void hsnCodesComeFromTheReferenceListForEveryTenant() throws Exception {
        SignedUp one = CrossTenantSupport.signUp(mvc, "hsnone", "items-terms");
        SignedUp two = CrossTenantSupport.signUp(mvc, "hsntwo", "items-terms");
        for (SignedUp who : new SignedUp[] { one, two }) {
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/items/hsn-codes")
                    .header("Authorization", who.bearer()))
                    .andExpect(MockMvcResultMatchers.status().isOk())
                    .andExpect(MockMvcResultMatchers.jsonPath("$.items[0].code").value("3004"));
        }
    }

    @Test
    void addsAMedicineWithItsProfileAndBarcodes() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "additem", "items-terms");
        Masters m = masters(owner);

        // The form's lists come from the API.
        call(get(ITEMS + "/add-options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.departments.length()").value(7)).andExpect(jsonPath("$.departments[0].code").value("PHARMA"))
                .andExpect(jsonPath("$.natures.length()").value(4)).andExpect(jsonPath("$.units.length()").value(3))
                .andExpect(jsonPath("$.categories[0].name").value("Analgesics"))
                .andExpect(jsonPath("$.therapeuticClasses[0].name").value("Antipyretic"))
                .andExpect(jsonPath("$.storageConditions[0].name").value("Below 25 C"))
                .andExpect(jsonPath("$.taxRates.length()").value(2)).andExpect(jsonPath("$.taxRates[0].rate").value("12.00"))
                .andExpect(jsonPath("$.schedules.length()").value(6)).andExpect(jsonPath("$.maxBarcodes").value(4))
                .andExpect(jsonPath("$.maxImages").value(5)).andExpect(jsonPath("$.maxImageBytes").value(1048576));

        // The GST of an HSN is shown, not typed.
        call(get(ITEMS + "/hsn-tax?hsn=30049099"), owner).andExpect(jsonPath("$.mapped").value(true))
                .andExpect(jsonPath("$.rate").value("12.00")).andExpect(jsonPath("$.cess").value("0.00"));
        call(get(ITEMS + "/hsn-tax?hsn=33049990"), owner).andExpect(jsonPath("$.mapped").value(false));
        call(get(ITEMS + "/hsn-tax?hsn=12"), owner).andExpect(status().isBadRequest());

        // A full medicine: identity, pack units with their conversion, a typed barcode and a generated one.
        String body = """
                {"code":"PCM650","name":"Paracip 650 Tablet","printName":"Paracip 650","marketedBy":"Cipla Health","brand":"Paracip","genericName":"Paracetamol",
                 "composition":"Paracetamol (650mg)","manufacturerName":"Demo Remedies Ltd","dosageForm":"Tablet",
                 "packType":"Strip","packQuantity":"15","packLabel":"strip of 15 tablets","schedule":"h","rxRequired":true,
                 "hsnCode":"30049099","department":"pharma","nature":"GOODS","categoryId":"%s","therapeuticClassId":"%s",
                 "storageConditionId":"%s","packUnitId":"%s","looseUnitId":"%s","taxInclusive":true,"shelfLifeMonths":36,
                 "remarks":"Keep dry","barcodes":["%s"],"generateBarcode":true}"""
                .formatted(m.category, m.therapeuticClass, m.storage, m.strip, m.tablet, EAN_A);
        String res = addItem(owner, body).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.item.name").value("Paracip 650 Tablet")).andExpect(jsonPath("$.item.marketedBy").value("Cipla Health")).andExpect(jsonPath("$.item.schedule").value("H"))
                .andExpect(jsonPath("$.item.manufacturerName").value("Demo Remedies Ltd")).andExpect(jsonPath("$.item.source").value("MANUAL"))
                .andExpect(jsonPath("$.profile.department").value("PHARMA")).andExpect(jsonPath("$.profile.departmentLabel").value("Pharma"))
                .andExpect(jsonPath("$.profile.natureLabel").value("Finished goods"))
                .andExpect(jsonPath("$.profile.category.name").value("Analgesics"))
                .andExpect(jsonPath("$.profile.therapeuticClass.name").value("Antipyretic"))
                .andExpect(jsonPath("$.profile.storageCondition.name").value("Below 25 C"))
                .andExpect(jsonPath("$.profile.packUnit.code").value("STRIP")).andExpect(jsonPath("$.profile.looseUnit.code").value("TAB"))
                .andExpect(jsonPath("$.profile.shelfLifeMonths").value(36)).andExpect(jsonPath("$.profile.batchEnabled").value(true))
                .andExpect(jsonPath("$.profile.gst.source").value("HSN")).andExpect(jsonPath("$.profile.gst.rate").value("12.00"))
                .andExpect(jsonPath("$.profile.gst.taxInclusive").value(true))
                .andExpect(jsonPath("$.profile.barcodes.length()").value(2))
                .andExpect(jsonPath("$.profile.barcodes[0].code").value(EAN_A)).andExpect(jsonPath("$.profile.barcodes[0].kind").value("EAN13"))
                .andExpect(jsonPath("$.profile.barcodes[1].kind").value("INTERNAL"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.item.id"));
        String own = JsonPath.read(res, "$.profile.barcodes[1].code");
        assertThat(own).hasSize(13).startsWith("2");

        call(get(ITEMS + "/" + id + "/profile"), owner).andExpect(jsonPath("$.hsnCode").value("30049099"))
                .andExpect(jsonPath("$.maxBarcodes").value(4));
        call(get(ITEMS + "/" + id), owner).andExpect(jsonPath("$.code").value("PCM650"));

        // Audit: the medicine's CREATE entry carries the extra fields by name; each barcode is an entry on the medicine.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'CREATE'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'UPDATE' and summary like 'Added barcode%'"))
                .isEqualTo(2);
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'ITEM' and action = 'CREATE'", String.class));
        assertThat(after).contains("\"department\": \"PHARMA\"").contains("\"category\": \"Analgesics\"")
                .contains("\"packUnit\": \"STRIP\"").contains("\"looseUnit\": \"TAB\"");

        // Only the name is needed; the rest waits for the pharmacist and the accountant.
        addItem(owner, "{\"name\":\"Plain Bandage\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile.nature").value("GOODS")).andExpect(jsonPath("$.profile.batchEnabled").value(true))
                .andExpect(jsonPath("$.profile.gst.source").value("NONE")).andExpect(jsonPath("$.profile.barcodes.length()").value(0))
                .andExpect(jsonPath("$.item.schedule").doesNotExist());
    }

    @Test
    void validationAndRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "addrules", "items-terms");
        Masters m = masters(owner);
        addItem(owner, "{\"name\":\"First\",\"code\":\"ONE\",\"packType\":\"Strip\",\"packQuantity\":\"10\"}").andExpect(status().isCreated());

        // Field errors all at once (Bean Validation); same messages as the Zod schema.
        addItem(owner, "{\"name\":\" \",\"code\":\"a b\",\"hsnCode\":\"123\",\"shelfLifeMonths\":0,\"packQuantity\":\"x\",\"remarks\":\"bad\\u0007\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'code')].message").value("Use letters, digits, / _ or - only."))
                .andExpect(jsonPath("$.errors[?(@.field == 'hsnCode')].message").value("HSN codes have 4, 6 or 8 digits."))
                .andExpect(jsonPath("$.errors[?(@.field == 'shelfLifeMonths')].message").value("Enter whole months from 1 to 600."))
                .andExpect(jsonPath("$.errors[?(@.field == 'remarks')]").exists());
        addItem(owner, "{\"name\":\"X\",\"barcodes\":[\"ab\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("barcodes[0]"));

        // The same code, or the same name and pack, is refused (409) and nothing is left behind.
        addItem(owner, "{\"name\":\"Second\",\"code\":\"one\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_CODE_TAKEN"));
        addItem(owner, "{\"name\":\"  FIRST \",\"packType\":\"strip\",\"packQuantity\":\"10\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_DUPLICATE"));
        addItem(owner, "{\"name\":\"First\",\"packType\":\"Strip\",\"packQuantity\":\"20\"}").andExpect(status().isCreated());
        addItem(owner, "{\"name\":\"X\",\"schedule\":\"Z9\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SCHEDULE_UNKNOWN"));
        addItem(owner, "{\"name\":\"X\",\"packQuantity\":\"0\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_PACK_QUANTITY_INVALID"));

        // Lists and masters are checked.
        addItem(owner, "{\"name\":\"X\",\"department\":\"NOPE\"}").andExpect(jsonPath("$.code").value("CATALOG_DEPARTMENT_UNKNOWN"));
        addItem(owner, "{\"name\":\"X\",\"nature\":\"NOPE\"}").andExpect(jsonPath("$.code").value("CATALOG_NATURE_UNKNOWN"));
        addItem(owner, "{\"name\":\"X\",\"categoryId\":\"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_NOT_FOUND"));
        // A therapeutic class is not a category (and the other way round).
        addItem(owner, "{\"name\":\"X\",\"categoryId\":\"%s\"}".formatted(m.therapeuticClass)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_NOT_FOUND"));
        addItem(owner, "{\"name\":\"X\",\"therapeuticClassId\":\"%s\"}".formatted(m.category)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CLASS_NOT_FOUND"));
        addItem(owner, "{\"name\":\"X\",\"storageConditionId\":\"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_STORAGE_NOT_FOUND"));
        addItem(owner, "{\"name\":\"X\",\"packUnitId\":\"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_UNIT_NOT_FOUND"));

        // Pharma medicines are always tracked by batch; other departments may switch it off.
        addItem(owner, "{\"name\":\"B1\",\"department\":\"PHARMA\",\"batchEnabled\":false}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_BATCH_REQUIRED"));
        addItem(owner, "{\"name\":\"B2\",\"department\":\"FMCG\",\"batchEnabled\":false,\"barcodeEnabled\":false}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile.batchEnabled").value(false)).andExpect(jsonPath("$.profile.barcodeEnabled").value(false));

        // Units: a loose unit needs a pack unit, a different one, and a conversion between them.
        addItem(owner, "{\"name\":\"U1\",\"looseUnitId\":\"%s\"}".formatted(m.tablet)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_UNIT_PACK_REQUIRED"));
        addItem(owner, "{\"name\":\"U2\",\"packUnitId\":\"%s\",\"looseUnitId\":\"%s\"}".formatted(m.strip, m.strip))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_UNIT_SAME"));
        addItem(owner, "{\"name\":\"U3\",\"packUnitId\":\"%s\",\"looseUnitId\":\"%s\"}".formatted(m.box, m.tablet))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_UNIT_NO_CONVERSION"));
        addItem(owner, "{\"name\":\"U4\",\"packUnitId\":\"%s\",\"looseUnitId\":\"%s\"}".formatted(m.strip, m.tablet)).andExpect(status().isCreated());

        // GST: an own rate only for a non-pharma medicine whose HSN has no mapping; the HSN's rate always wins.
        addItem(owner, "{\"name\":\"G1\",\"department\":\"PHARMA\",\"taxRateId\":\"%s\"}".formatted(m.rate18))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_OWN_GST_NOT_ALLOWED"));
        addItem(owner, "{\"name\":\"G2\",\"taxRateId\":\"%s\"}".formatted(m.rate18)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_OWN_GST_NOT_ALLOWED"));
        addItem(owner, "{\"name\":\"G3\",\"department\":\"FMCG\",\"hsnCode\":\"30049099\",\"taxRateId\":\"%s\"}".formatted(m.rate18))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_TAX_FROM_HSN"));
        addItem(owner, "{\"name\":\"G4\",\"department\":\"FMCG\",\"taxRateId\":\"%s\"}".formatted(UUID.randomUUID()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));
        addItem(owner, "{\"name\":\"Soap\",\"department\":\"COSMETICS\",\"hsnCode\":\"34011110\",\"taxRateId\":\"%s\"}".formatted(m.rate18))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.profile.gst.source").value("ITEM"))
                .andExpect(jsonPath("$.profile.gst.rate").value("18.00"));
        // An ended mapping stops applying: the medicine then shows no GST of its own.
        addItem(owner, "{\"name\":\"G5\",\"hsnCode\":\"30049099\"}").andExpect(jsonPath("$.profile.gst.source").value("HSN"));

        // Barcodes in the same request: a wrong check digit or a repeat refuses the whole medicine.
        long before = count(owner, "select count(*) from item");
        addItem(owner, "{\"name\":\"K1\",\"barcodes\":[\"4006381333932\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_BARCODE_INVALID"));
        addItem(owner, "{\"name\":\"K2\",\"barcodes\":[\"%s\",\"%s\"]}".formatted(EAN_A, EAN_A)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_DUPLICATE_BARCODE"));
        addItem(owner, "{\"name\":\"K3\",\"barcodes\":[\"%s\"]}".formatted(EAN_A)).andExpect(status().isCreated());
        addItem(owner, "{\"name\":\"K4\",\"barcodes\":[\"%s\"]}".formatted(EAN_A)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_DUPLICATE_BARCODE")).andExpect(jsonPath("$.detail").value("This barcode is already on K3."));
        addItem(owner, "{\"name\":\"K5\",\"barcodes\":[\"AAA1\",\"AAA2\",\"AAA3\",\"AAA4\"],\"generateBarcode\":true}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CATALOG_BARCODE_LIMIT"));
        assertThat(count(owner, "select count(*) from item")).isEqualTo(before + 1); // only K3

        // The database says the same: pharma without batch, a bad check digit and a repeated code are refused.
        UUID k3 = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select id from item where name = 'K3'", UUID.class));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update item set department = 'PHARMA', batch_enabled = false where id = ?", k3))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update item set loose_unit_id = ? where id = ?", m.tablet, k3))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at) values (?, ?, ?, '4006381333932', 'EAN13', now(), now())",
                UUID.randomUUID(), owner.tenantId(), k3))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at) values (?, ?, ?, ?, 'OTHER', now(), now())",
                UUID.randomUUID(), owner.tenantId(), k3, EAN_A.toLowerCase()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at) values (?, ?, ?, '12', 'OTHER', now(), now())",
                UUID.randomUUID(), owner.tenantId(), k3))).isInstanceOf(Exception.class);
    }

    @Test
    void barcodeMaster() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "barcodes", "items-terms");
        UUID a = item(owner, "{\"name\":\"Alpha Tablet\",\"code\":\"ALP\"}");
        UUID b = item(owner, "{\"name\":\"Beta Syrup\"}");

        // Kinds: read from the code. Unique in the business ignoring case; the second medicine can't take it.
        String added = postJson(ITEMS + "/" + a + "/barcodes", owner, "{\"code\":\" %s \"}".formatted(EAN_A))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("EAN13")).andExpect(jsonPath("$.kindLabel").value("EAN-13"))
                .andExpect(jsonPath("$.itemName").value("Alpha Tablet")).andReturn().getResponse().getContentAsString();
        UUID barcodeA = UUID.fromString(JsonPath.read(added, "$.id"));
        postJson(ITEMS + "/" + a + "/barcodes", owner, "{\"code\":\"%s\"}".formatted(EAN_B)).andExpect(jsonPath("$.kind").value("EAN8"));
        postJson(ITEMS + "/" + a + "/barcodes", owner, "{\"code\":\"sup-77\"}").andExpect(jsonPath("$.kind").value("OTHER"));
        postJson(ITEMS + "/" + b + "/barcodes", owner, "{\"code\":\"%s\"}".formatted(EAN_A)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_DUPLICATE_BARCODE")).andExpect(jsonPath("$.detail").value("This barcode is already on Alpha Tablet."));
        postJson(ITEMS + "/" + b + "/barcodes", owner, "{\"code\":\"SUP-77\"}").andExpect(status().isConflict());
        postJson(ITEMS + "/" + b + "/barcodes", owner, "{\"code\":\"4006381333930\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_BARCODE_INVALID"));
        postJson(ITEMS + "/" + b + "/barcodes", owner, "{\"code\":\"\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));

        // Own labels count up from the business's counter; the limit is configuration (4 here).
        postJson(ITEMS + "/" + a + "/barcodes/generate", owner, null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("2000000000015")).andExpect(jsonPath("$.kind").value("INTERNAL"));
        postJson(ITEMS + "/" + a + "/barcodes/generate", owner, null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BARCODE_LIMIT"));
        postJson(ITEMS + "/" + b + "/barcodes/generate", owner, null).andExpect(jsonPath("$.code").value("2000000000022"));
        call(get(ITEMS + "/" + a + "/barcodes"), owner).andExpect(jsonPath("$.max").value(4))
                .andExpect(jsonPath("$.items.length()").value(4)).andExpect(jsonPath("$.items[0].code").value(EAN_A));
        // A hand-typed own-label code is skipped by the generator, never reused.
        postJson(ITEMS + "/" + b + "/barcodes", owner, "{\"code\":\"2000000000039\"}").andExpect(jsonPath("$.kind").value("INTERNAL"));
        postJson(ITEMS + "/" + b + "/barcodes/generate", owner, null).andExpect(jsonPath("$.code").value("2000000000046"));

        // The list: by medicine name, search over code and medicine, kind filter, paging, a scan lookup.
        call(get(BARCODES + "?size=100"), owner).andExpect(jsonPath("$.totalItems").value(7)).andExpect(jsonPath("$.items[0].itemName").value("Alpha Tablet"));
        call(get(BARCODES + "?q=beta"), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BARCODES + "?q=4006"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BARCODES + "?q=alp"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(BARCODES + "?kind=INTERNAL"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(BARCODES + "?size=3&page=2"), owner).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(3));
        call(get(BARCODES + "?q=a"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_SEARCH_TOO_SHORT"));
        call(get(BARCODES + "?kind=NOPE"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_BARCODE_KIND_UNKNOWN"));
        call(get(BARCODES + "?size=500"), owner).andExpect(status().isBadRequest());
        call(get(BARCODES + "/kinds"), owner).andExpect(jsonPath("$.length()").value(6)).andExpect(jsonPath("$[0].code").value("EAN13"));
        call(get(BARCODES + "/lookup?code=" + EAN_A), owner).andExpect(jsonPath("$.itemId").value(a.toString()));
        call(get(BARCODES + "/lookup?code=SUP-77"), owner).andExpect(jsonPath("$.itemName").value("Alpha Tablet"));
        call(get(BARCODES + "/lookup?code=9999999999994"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BARCODE_NOT_FOUND"));

        // Remove: gone for good (and audited); another medicine's barcode id is a 404.
        call(delete(ITEMS + "/" + b + "/barcodes/" + barcodeA), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BARCODE_NOT_FOUND"));
        call(delete(ITEMS + "/" + a + "/barcodes/" + barcodeA), owner).andExpect(status().isNoContent());
        call(get(BARCODES + "/lookup?code=" + EAN_A), owner).andExpect(status().isNotFound());
        postJson(ITEMS + "/" + b + "/barcodes", owner, "{\"code\":\"%s\"}".formatted(EAN_A)).andExpect(status().isCreated());
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'DELETE'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM' and action = 'UPDATE' and summary like 'Added barcode%'"))
                .isEqualTo(8);

        // Merging a duplicate hands its barcodes to the survivor, in the merge's own transaction.
        UUID dup = item(owner, "{\"name\":\"Alpha Tablet copy\"}");
        postJson(ITEMS + "/" + dup + "/barcodes", owner, "{\"code\":\"COPY-1\"}").andExpect(status().isCreated());
        long keepVersion = JsonPath.parse(call(get(ITEMS + "/" + a), owner).andReturn().getResponse().getContentAsString()).read("$.version", Long.class);
        long dupVersion = JsonPath.parse(call(get(ITEMS + "/" + dup), owner).andReturn().getResponse().getContentAsString()).read("$.version", Long.class);
        postJson(ITEMS + "/merge", owner, "{\"keepId\":\"%s\",\"mergeId\":\"%s\",\"keepVersion\":%d,\"mergeVersion\":%d}"
                .formatted(a, dup, keepVersion, dupVersion)).andExpect(status().isOk());
        call(get(BARCODES + "/lookup?code=COPY-1"), owner).andExpect(jsonPath("$.itemId").value(a.toString()));
        postJson(ITEMS + "/" + dup + "/barcodes", owner, "{\"code\":\"NEW-1\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGED"));
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "addtena", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "addtenb", "items-terms");
        Masters ma = masters(a);
        UUID itemA = item(a, "{\"name\":\"A Only Tablet\",\"barcodes\":[\"%s\"]}".formatted(EAN_A));

        // The other business sees none of it: profile, barcodes, lookup and the list are empty or 404, never 403.
        call(get(ITEMS + "/" + itemA + "/profile"), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        call(get("/api/v1/items/{id}/barcodes", itemA), b).andExpect(status().isNotFound());
        postJson(ITEMS + "/" + itemA + "/barcodes", b, "{\"code\":\"STEAL-1\"}").andExpect(status().isNotFound());
        postJson(ITEMS + "/" + itemA + "/barcodes/generate", b, null).andExpect(status().isNotFound());
        call(get(BARCODES + "/lookup?code=" + EAN_A), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_BARCODE_NOT_FOUND"));
        call(get(BARCODES), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BARCODES + "?q=" + EAN_A), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(ITEMS + "/add-options"), b).andExpect(jsonPath("$.units.length()").value(0)).andExpect(jsonPath("$.categories.length()").value(0))
                .andExpect(jsonPath("$.taxRates.length()").value(0));
        call(get(ITEMS + "/hsn-tax?hsn=30049099"), b).andExpect(jsonPath("$.mapped").value(false));

        // A medicine can't point at the other business's masters, and the same barcode may be used by both.
        addItem(b, "{\"name\":\"B1\",\"categoryId\":\"%s\"}".formatted(ma.category)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_NOT_FOUND"));
        addItem(b, "{\"name\":\"B2\",\"therapeuticClassId\":\"%s\"}".formatted(ma.therapeuticClass)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_CLASS_NOT_FOUND"));
        addItem(b, "{\"name\":\"B3\",\"storageConditionId\":\"%s\"}".formatted(ma.storage)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_STORAGE_NOT_FOUND"));
        addItem(b, "{\"name\":\"B4\",\"packUnitId\":\"%s\"}".formatted(ma.strip)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_NOT_FOUND"));
        addItem(b, "{\"name\":\"B5\",\"department\":\"FMCG\",\"taxRateId\":\"%s\"}".formatted(ma.rate18)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));
        addItem(b, "{\"name\":\"A Only Tablet\",\"barcodes\":[\"%s\"]}".formatted(EAN_A)).andExpect(status().isCreated());
        // The other business's HSN mapping does not apply to this one.
        addItem(b, "{\"name\":\"B6\",\"hsnCode\":\"30049099\"}").andExpect(jsonPath("$.profile.gst.source").value("NONE"));

        // A billing operator (catalog.item.view only) may look, scan and read the profile, but not add or change.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(BARCODES).header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(BARCODES + "/lookup?code=" + EAN_A).header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(ITEMS + "/" + itemA + "/profile").header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(ITEMS + "/" + itemA + "/barcodes").header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(ITEMS + "/add-options").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(ITEMS + "/hsn-tax?hsn=30049099").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(post(ITEMS).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nope\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(ITEMS + "/" + itemA + "/barcodes").header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"NOPE-1\"}")).andExpect(status().isForbidden());
        mvc.perform(post(ITEMS + "/" + itemA + "/barcodes/generate").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(delete(ITEMS + "/" + itemA + "/barcodes/" + UUID.randomUUID()).header("Authorization", billing)).andExpect(status().isForbidden());
        // Label printing (INV-15): the options are configuration for owner and inventory manager only.
        call(get(BARCODES + "/label-options"), a).andExpect(status().isOk()).andExpect(jsonPath("$.sizes.length()").value(3))
                .andExpect(jsonPath("$.sizes[1].code").value("STANDARD_50X25")).andExpect(jsonPath("$.sizes[1].widthMm").value("50"))
                .andExpect(jsonPath("$.fields.length()").value(6)).andExpect(jsonPath("$.fields[0].code").value("NAME"))
                .andExpect(jsonPath("$.maxPerJob").value(200));
        call(get(BARCODES + "/label-options"), b).andExpect(status().isOk());
        mvc.perform(get(BARCODES + "/label-options").header("Authorization", billing)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(BARCODES + "/label-options").header("Authorization", staffBearer(a, "INVENTORY_MANAGER"))).andExpect(status().isOk());
        mvc.perform(get(BARCODES + "/label-options").header("Authorization", staffBearer(a, "PHARMACIST"))).andExpect(status().isForbidden());
        // An inventory manager can add.
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(post(ITEMS).header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"By Manager\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void defaultWarehousesAreCheckedStoredAndKeptToTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "whda", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "whdb", "items-terms");
        UUID in = warehouse(a, "RCV", "Receiving godown", true);
        UUID out = warehouse(a, "DSP", "Dispatch room", true);
        UUID closed = warehouse(a, "OLD", "Closed godown", false);
        UUID theirs = warehouse(b, "OTH", "Other godown", true);

        String made = addItem(a, ("{\"name\":\"Warehouse Tablet\",\"defaults\":{\"defaultInWarehouseId\":\"%s\","
                + "\"defaultOutWarehouseId\":\"%s\"}}").formatted(in, out)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.item.id");
        call(get(ITEMS + "/" + id + "/profile"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.defaults.defaultInWarehouse.name").value("Receiving godown"))
                .andExpect(jsonPath("$.defaults.defaultOutWarehouse.name").value("Dispatch room"));

        // A closed warehouse, another business's warehouse and an unknown id are all refused, and nothing is saved.
        for (UUID bad : new UUID[] { closed, theirs, UUID.randomUUID() }) {
            addItem(a, "{\"name\":\"Refused\",\"defaults\":{\"defaultInWarehouseId\":\"" + bad + "\"}}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CATALOG_DEFAULT_WAREHOUSE_INVALID"));
        }
        assertThat(count(a, "select count(*) from item")).isEqualTo(1);
        // The database holds it too: a warehouse of another business can't be pointed at, even by a direct update.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update item set default_in_warehouse_id = ? where id = ?", theirs, UUID.fromString(id))))
                .isInstanceOf(Exception.class);
    }

    /** A signed-up business has no branch yet: the first call adds a company and a head office, later calls reuse them. */
    private UUID warehouse(SignedUp who, String code, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            java.util.List<UUID> branches = jdbc.queryForList("select id from branch", UUID.class);
            UUID branch;
            if (branches.isEmpty()) {
                UUID company = Uuids.v7();
                branch = Uuids.v7();
                jdbc.update("""
                        insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                             state_code, created_at, updated_at)
                        values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                                '33', now(), now())""", company, who.tenantId());
                jdbc.update("""
                        insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                            city, state_code, created_at, updated_at)
                        values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                        branch, who.tenantId(), company);
            } else {
                branch = branches.get(0);
            }
            jdbc.update("""
                    insert into warehouse (id, tenant_id, branch_id, code, name, is_active, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), branch, code, name, active);
            return null;
        });
        return id;
    }

    // ---------------------------------------------------------------- helpers

    /** Units with a strip-to-tablet conversion, a category, a class, a storage condition and two GST rates (one mapped to an HSN). */
    @Test
    void priceAndStockDefaultsAreCheckedStoredAndKeptToTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "defa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "defb", "items-terms");
        UUID mine = supplier(a, "Anand Pharma");
        UUID theirs = supplier(b, "Other Pharma");

        String made = addItem(a, """
                {"name":"Defaults Tablet","defaults":{"purchaseDiscountPct":"10","saleDiscountPct":"5","maxDiscountPct":"8",
                 "minMarkupPct":"12.5","maxMarkupPct":"40","commissionPct":"2","leadTimeDays":4,
                 "preferredSupplierIds":["%s"]}}""".formatted(mine)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.item.id");
        call(get(ITEMS + "/" + id + "/profile"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.defaults.maxDiscountPct").value("8.00"))
                .andExpect(jsonPath("$.defaults.leadTimeDays").value(4))
                .andExpect(jsonPath("$.defaults.preferredSuppliers[0].name").value("Anand Pharma"));
        call(get(ITEMS + "/" + id + "/profile"), b).andExpect(status().isNotFound());

        String[][] bad = {
                { "{\"maxDiscountPct\":\"101\"}", "CATALOG_PERCENT_INVALID" },
                { "{\"saleDiscountPct\":\"9\",\"maxDiscountPct\":\"8\"}", "CATALOG_DISCOUNT_ORDER_INVALID" },
                { "{\"minMarkupPct\":\"20\",\"maxMarkupPct\":\"10\"}", "CATALOG_MARKUP_ORDER_INVALID" },
                { "{\"preferredSupplierIds\":[\"" + theirs + "\"]}", "CATALOG_PREFERRED_SUPPLIER_INVALID" },
                { "{\"preferredSupplierIds\":[\"" + mine + "\",\"" + mine + "\"]}",
                        "CATALOG_PREFERRED_SUPPLIER_INVALID" } };
        for (String[] one : bad) {
            addItem(a, "{\"name\":\"Refused\",\"defaults\":" + one[0] + "}").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(one[1]));
        }
        addItem(a, "{\"name\":\"Late\",\"defaults\":{\"leadTimeDays\":366}}").andExpect(status().isBadRequest());
        assertThat(count(a, "select count(*) from item")).isEqualTo(1);
        assertThat(count(a, "select count(*) from item_preferred_supplier")).isEqualTo(1);
    }

    private UUID supplier(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, true, now(), now())""", id, who.tenantId(), name));
        return id;
    }

    private Masters masters(SignedUp owner) throws Exception {
        UUID strip = create(owner, "/api/v1/units", "{\"code\":\"STRIP\",\"name\":\"Strip\",\"allowsDecimal\":false}");
        UUID tablet = create(owner, "/api/v1/units", "{\"code\":\"TAB\",\"name\":\"Tablet\",\"allowsDecimal\":false}");
        UUID box = create(owner, "/api/v1/units", "{\"code\":\"BOX\",\"name\":\"Box\",\"allowsDecimal\":false}");
        create(owner, "/api/v1/unit-conversions", "{\"fromUnitId\":\"%s\",\"toUnitId\":\"%s\",\"factor\":\"10\"}".formatted(strip, tablet));
        UUID category = create(owner, "/api/v1/item-categories", "{\"kind\":\"CATEGORY\",\"name\":\"Analgesics\"}");
        UUID therapeuticClass = create(owner, "/api/v1/item-categories", "{\"kind\":\"THERAPEUTIC_CLASS\",\"name\":\"Antipyretic\"}");
        UUID storage = create(owner, "/api/v1/storage-conditions", "{\"name\":\"Below 25 C\",\"coldChain\":false}");
        String from = LocalDate.now().minusYears(1).toString();
        UUID rate12 = create(owner, "/api/v1/tax-rates", "{\"rate\":\"12.00\",\"validFrom\":\"%s\"}".formatted(from));
        UUID rate18 = create(owner, "/api/v1/tax-rates", "{\"rate\":\"18.00\",\"validFrom\":\"%s\"}".formatted(from));
        create(owner, "/api/v1/hsn-rates", "{\"hsn\":\"30049099\",\"taxRateId\":\"%s\",\"validFrom\":\"%s\"}".formatted(rate12, from));
        return new Masters(strip, tablet, box, category, therapeuticClass, storage, rate12, rate18);
    }

    private UUID create(SignedUp who, String url, String json) throws Exception {
        String res = postJson(url, who, json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private UUID item(SignedUp who, String json) throws Exception {
        String res = addItem(who, json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.item.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions addItem(SignedUp who, String json) throws Exception {
        return postJson(ITEMS, who, json);
    }

    private ResultActions postJson(String url, SignedUp who, String json) throws Exception {
        MockHttpServletRequestBuilder req = post(url);
        if (json != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return call(req, who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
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
