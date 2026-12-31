package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier;
import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier.Failure;
import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier.GstinDetails;
import com.setupsworks.marunthagam.modules.integrations.api.GstinVerifier.GstinLookupException;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Add supplier and Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24) on PostgreSQL 17: the whole party with its
 * contacts, addresses and licences in one call, automatic codes, the four layers of validation (Bean Validation 400,
 * service rules 422 / 409, database constraints), permissions per role, the audit entry and other tenants. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyAddIntegrationTest {

    private static final String SUPPLIERS = "/api/v1/suppliers";
    private static final String CUSTOMERS = "/api/v1/customers";
    // Synthetic GSTINs with a correct check character (27 = Maharashtra, 33 = Tamil Nadu).
    private static final String GSTIN_27 = "27AAAAA0000A1Z2";
    private static final String GSTIN_27_B = "27CCCCC2222C1Z8";
    private static final String GSTIN_33 = "33BBBBB1111B1ZU";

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

    @MockitoBean
    GstinVerifier verifier;

    /** The provider is off unless a test says what the portal answers (as in production with provider "none"). */
    @BeforeEach
    void providerOff() {
        when(verifier.lookup(org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new GstinLookupException(Failure.UNAVAILABLE, "provider off"));
    }

    /** A GSTIN with a right check character; the service caches by GSTIN, so each test uses its own. */
    private static String gstin(String first14) {
        for (char ch : "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray()) {
            if (Gstin.hasValidFormat(first14 + ch) && Gstin.hasValidCheckCharacter(first14 + ch)) {
                return first14 + ch;
            }
        }
        throw new IllegalStateException(first14);
    }

    @Test
    void addsSupplierWithEverythingAndOpensIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd1", "items-terms");

        String res = call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(supplier("Alpha Distributors", GSTIN_27, "27")), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.code").value("SUP-000001")).andExpect(jsonPath("$.type").value("SUPPLIER"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(supplier("Beta Distributors", GSTIN_27_B, "27")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("SUP-000002"));

        call(get(SUPPLIERS + "/" + id), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.gstin").value(GSTIN_27))
                .andExpect(jsonPath("$.stateCode").value("27"))
                .andExpect(jsonPath("$.phone").value("9876543210"))
                .andExpect(jsonPath("$.creditDays").value(30))
                .andExpect(jsonPath("$.profile.kind").value("DISTRIBUTOR"))
                .andExpect(jsonPath("$.profile.registrationType").value("REGULAR"))
                .andExpect(jsonPath("$.profile.rateMode").value("EXCLUSIVE"))
                .andExpect(jsonPath("$.profile.creditLimit").value("250000.50"))
                .andExpect(jsonPath("$.profile.contacts.length()").value(2))
                .andExpect(jsonPath("$.profile.contacts[0].type").value("PRIMARY"))
                .andExpect(jsonPath("$.profile.addresses.length()").value(2))
                .andExpect(jsonPath("$.profile.addresses[0].type").value("BILLING"))
                .andExpect(jsonPath("$.profile.addresses[0].pincode").value("400001"))
                .andExpect(jsonPath("$.profile.licences.length()").value(2));

        // Audited, and the audit entry carries counts, not the contacts' phone numbers.
        Integer audits = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'SUPPLIER' and entity_id = ? and action = 'CREATE'",
                Integer.class, id));
        assertThat(audits).isEqualTo(1);
    }

    @Test
    void addsCustomersAndRetailersWithTheirPartyType() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd2", "items-terms");

        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Gamma Medicals", "RETAILER", "REGULAR", GSTIN_27, "27", "[]")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("RETAILER"))
                .andExpect(jsonPath("$.code").value("RET-000001"));
        // A retail person without GSTIN: unregistered, only a phone is needed.
        String res = call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Ramesh Example", "RETAIL", "UNREGISTERED", null, "33", "[]")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("CUSTOMER"))
                .andExpect(jsonPath("$.code").value("CUS-000001")).andReturn().getResponse().getContentAsString();
        call(get(CUSTOMERS + "/" + JsonPath.read(res, "$.id")), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("CUSTOMER")).andExpect(jsonPath("$.stateCode").value("33"))
                .andExpect(jsonPath("$.profile.kind").value("RETAIL"));
        // POS-31: a person with no GSTIN needs no address; a retailer and a supplier still do.
        String noAddress = party("Counter Person", "RETAIL", "UNREGISTERED", null, "33", "[]")
                .replaceAll("(?s)\"addresses\":\\[.*?\\],\\s*\"licences\"", "\"addresses\":[],\"licences\"");
        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON).content(noAddress), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("CUSTOMER"));
        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON)
                .content(noAddress.replace("Counter Person", "Counter Shop").replace("\"RETAIL\"", "\"RETAILER\"")), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_BILLING_ADDRESS_REQUIRED"))
                .andExpect(jsonPath("$.field").value("addresses"));
        // A supplier type is not a customer type.
        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Delta", "DISTRIBUTOR", "UNREGISTERED", null, "33", "[]")), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_OPTION_INVALID"))
                .andExpect(jsonPath("$.field").value("kind"));
    }

    @Test
    void automaticCodeSkipsATypedOne() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd3", "items-terms");
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Typed Code Supplier", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"code\":null", "\"code\":\"SUP-000001\"")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("SUP-000001"));
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Auto Code Supplier", "OTHER", "UNREGISTERED", null, "33", "[]")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("SUP-000002"));
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Same Code Supplier", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"code\":null", "\"code\":\"sup-000001\"")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_CODE_TAKEN"));
    }

    @Test
    void bodyShapeIsCheckedFirst() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd4", "items-terms");
        String body = party("Shape Supplier", "OTHER", "UNREGISTERED", null, "33", "[]")
                .replace("\"mobile\":\"9876543210\"", "\"mobile\":\"1234567890\"")
                .replace("\"pincode\":\"600001\"", "\"pincode\":\"060001\"");
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'contacts[0].mobile')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'addresses[0].pincode')]").exists());
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
    }

    @Test
    void businessRulesAnswer422() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd5", "items-terms");
        // A Regular supplier needs a GSTIN; an unregistered one must not have it.
        post422(owner, party("No Gstin", "OTHER", "REGULAR", null, "33", "[]"), "PARTY_GSTIN_REQUIRED", "gstin");
        post422(owner, party("Gstin Not Allowed", "OTHER", "UNREGISTERED", GSTIN_33, "33", "[]"), "PARTY_GSTIN_NOT_ALLOWED", "gstin");
        // Wrong check character; unknown state digits.
        post422(owner, party("Bad Check", "OTHER", "REGULAR", "33BBBBB1111B1ZA", "33", "[]"), "PARTY_GSTIN_INVALID", "gstin");
        // Billing state must equal the GSTIN state.
        post422(owner, party("State Mismatch", "OTHER", "REGULAR", GSTIN_27, "33", "[]"), "PARTY_GSTIN_STATE_MISMATCH", "addresses.0.stateCode");
        // Unknown registration type and rate mode.
        post422(owner, party("Bad Registration", "OTHER", "MADE_UP", null, "33", "[]"), "PARTY_OPTION_INVALID", "registrationType");
        post422(owner, party("Bad Rate", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"rateMode\":\"EXCLUSIVE\"", "\"rateMode\":\"SIDEWAYS\""),
                "PARTY_OPTION_INVALID", "rateMode");
        // Contacts: none primary, two primaries, primary without mobile.
        post422(owner, party("No Primary", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"type\":\"PRIMARY\"", "\"type\":\"ACCOUNTS\""),
                "PARTY_PRIMARY_CONTACT_REQUIRED", "contacts");
        post422(owner, party("Two Primaries", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"type\":\"ORDERS\"", "\"type\":\"PRIMARY\""),
                "PARTY_PRIMARY_CONTACT_DUPLICATE", "contacts");
        post422(owner, party("Primary No Mobile", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"mobile\":\"9876543210\"", "\"mobile\":null"),
                "PARTY_CONTACT_MOBILE_REQUIRED", "contacts.0.mobile");
        // Addresses: no billing, two billing.
        post422(owner, party("No Billing", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"type\":\"BILLING\"", "\"type\":\"SHIPPING\""),
                "PARTY_BILLING_ADDRESS_REQUIRED", "addresses");
        post422(owner, party("Two Billing", "OTHER", "UNREGISTERED", null, "33", "[]").replace("\"type\":\"GODOWN\"", "\"type\":\"BILLING\""),
                "PARTY_BILLING_ADDRESS_DUPLICATE", "addresses");
        // Licences: drug licence without a form, a form on FSSAI, FSSAI not 14 digits, dates the wrong way round, a twin.
        post422(owner, party("Licence A", "OTHER", "UNREGISTERED", null, "33", licence("DRUG", null, "DL-1234", "2026-01-01", "2030-01-01")),
                "PARTY_OPTION_INVALID", "licences.0.form");
        post422(owner, party("Licence B", "OTHER", "UNREGISTERED", null, "33", licence("DRUG", "99Z", "DL-1234", "2026-01-01", "2030-01-01")),
                "PARTY_OPTION_INVALID", "licences.0.form");
        post422(owner, party("Licence C", "OTHER", "UNREGISTERED", null, "33", licence("FSSAI", "20", "12345678901234", "2026-01-01", "2030-01-01")),
                "PARTY_OPTION_INVALID", "licences.0.form");
        post422(owner, party("Licence D", "OTHER", "UNREGISTERED", null, "33", licence("FSSAI", null, "1234", "2026-01-01", "2030-01-01")),
                "PARTY_LICENCE_INVALID", "licences.0.number");
        post422(owner, party("Licence E", "OTHER", "UNREGISTERED", null, "33", licence("NDPS", null, "NDPS-001", "2031-01-01", "2030-01-01")),
                "PARTY_LICENCE_INVALID", "licences.0.validTo");
        String twin = licence("NDPS", null, "NDPS-001", "2026-01-01", "2030-01-01");
        post422(owner, party("Licence F", "OTHER", "UNREGISTERED", null, "33", twin.substring(0, twin.length() - 1) + "," + twin.substring(1)),
                "PARTY_LICENCE_DUPLICATE", "licences.1.number");
        // An expired licence is accepted: the rule for expiry is not confirmed.
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Expired Licence", "OTHER", "UNREGISTERED", null, "33", licence("DRUG", "20B", "DL-OLD-1", "2010-01-01", "2012-01-01"))), owner)
                .andExpect(status().isCreated());
    }

    @Test
    void duplicatesAnswer409() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd6", "items-terms");
        String first = party("Dup Supplier", "OTHER", "REGULAR", GSTIN_27, "27", "[]");
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(first), owner).andExpect(status().isCreated());
        // Same name (case and spaces ignored) and same GSTIN.
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("  dup   SUPPLIER ", "OTHER", "UNREGISTERED", null, "33", "[]")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NAME_TAKEN"))
                .andExpect(jsonPath("$.field").value("name"));
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Other Name", "OTHER", "REGULAR", GSTIN_27, "27", "[]")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_GSTIN_TAKEN"));
        // A customer may share a supplier's name and GSTIN (a firm can be both).
        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Dup Supplier", "RETAILER", "REGULAR", GSTIN_27, "27", "[]")), owner)
                .andExpect(status().isCreated());
        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON)
                .content(party("Dup Supplier", "RETAILER", "UNREGISTERED", null, "27", "[]")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NAME_TAKEN"));
    }

    @Test
    void permissionsFollowTheRoles() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd7", "items-terms");
        String body = party("Role Supplier", "OTHER", "UNREGISTERED", null, "33", "[]");
        String customerBody = party("Role Customer", "RETAIL", "UNREGISTERED", null, "33", "[]");
        // Suppliers: owner, branch manager and inventory manager; customers: owner, branch manager, billing operator.
        mvc.perform(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(party("Bm Supplier", "OTHER", "UNREGISTERED", null, "33", "[]"))
                .header("Authorization", staffBearer(owner, "BRANCH_MANAGER"))).andExpect(status().isCreated());
        mvc.perform(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(party("Im Supplier", "OTHER", "UNREGISTERED", null, "33", "[]"))
                .header("Authorization", staffBearer(owner, "INVENTORY_MANAGER"))).andExpect(status().isCreated());
        for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST", "ACCOUNTANT" }) {
            mvc.perform(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("Authorization", staffBearer(owner, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON).content(party("Bo Customer", "RETAIL", "UNREGISTERED", null, "33", "[]"))
                .header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isCreated());
        for (String role : new String[] { "INVENTORY_MANAGER", "PHARMACIST", "ACCOUNTANT" }) {
            mvc.perform(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON).content(customerBody)
                    .header("Authorization", staffBearer(owner, role))).andExpect(status().isForbidden());
        }
        mvc.perform(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
    }

    @Test
    void optionsAreServedAndOtherTenantsStayApart() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "padd8a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "padd8b", "items-terms");

        call(get("/api/v1/party-options"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplierTypes[0].code").value("MANUFACTURER"))
                .andExpect(jsonPath("$.customerTypes.length()").value(5))
                .andExpect(jsonPath("$.registrationTypes[?(@.code == 'REGULAR')].gstinRule").value("REQUIRED"))
                .andExpect(jsonPath("$.registrationTypes[?(@.code == 'UNREGISTERED')].gstinRule").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.drugLicenceForms.length()").value(6))
                .andExpect(jsonPath("$.states[?(@.code == '33')].name").value("Tamil Nadu"));
        mvc.perform(get("/api/v1/party-options").header("Authorization", staffBearer(a, "PHARMACIST")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/party-options")).andExpect(status().isUnauthorized());

        String res = call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(supplier("Tenant A Supplier", GSTIN_27, "27")), a).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");

        // Tenant B cannot open it, and its own counter starts at 1 with the same name and GSTIN free to use.
        call(get(SUPPLIERS + "/" + id), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(supplier("Tenant A Supplier", GSTIN_27, "27")), b).andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SUP-000001"));
        // Row-level security: B sees none of A's child rows, whatever the query.
        Integer seen = TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForObject(
                "select count(*) from party_contact where party_id = ?::uuid", Integer.class, id));
        assertThat(seen).isZero();
    }

    @Test
    void databaseHoldsTheInvariantsToo() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "padd9", "items-terms");
        String res = call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON)
                .content(supplier("Constraint Supplier", GSTIN_27, "27")), owner).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));
        Instant now = Instant.now();
        java.sql.Timestamp ts = java.sql.Timestamp.from(now);

        // A second billing address, a second primary contact, a bad PIN and an FSSAI of the wrong length are refused.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city, created_at, updated_at)
                values (?, ?, ?, 'BILLING', 'Second', '400001', '27', 'Mumbai', ?, ?)""",
                UUID.randomUUID(), owner.tenantId(), id, ts, ts))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into party_contact (id, tenant_id, party_id, contact_type, person, mobile, created_at, updated_at)
                values (?, ?, ?, 'PRIMARY', 'Second', '9876543211', ?, ?)""",
                UUID.randomUUID(), owner.tenantId(), id, ts, ts))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city, created_at, updated_at)
                values (?, ?, ?, 'SHIPPING', 'Lane', '000001', '27', 'Mumbai', ?, ?)""",
                UUID.randomUUID(), owner.tenantId(), id, ts, ts))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into party_licence (id, tenant_id, party_id, kind, number, valid_to, created_at, updated_at)
                values (?, ?, ?, 'FSSAI', '123', date '2030-01-01', ?, ?)""",
                UUID.randomUUID(), owner.tenantId(), id, ts, ts))).isInstanceOf(DataIntegrityViolationException.class);
        // A child row cannot point at another tenant's party.
        SignedUp other = CrossTenantSupport.signUp(mvc, "padd9b", "items-terms");
        assertThatThrownBy(() -> TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.update("""
                insert into party_contact (id, tenant_id, party_id, contact_type, person, mobile, created_at, updated_at)
                values (?, ?, ?, 'ACCOUNTS', 'Intruder', '9876543211', ?, ?)""",
                UUID.randomUUID(), other.tenantId(), id, ts, ts))).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- helpers

    private static GstinDetails portal(String gstin, String status) {
        return new GstinDetails(gstin, "Portal Legal Name Ltd", "Portal Trade", status, "REGULAR",
                java.time.LocalDate.of(2020, 1, 1), "CANCELLED".equals(status) ? java.time.LocalDate.of(2025, 5, 5) : null,
                "Private Limited Company", java.util.List.of(), false, null, "test", java.time.Instant.parse("2026-12-15T10:00:00Z"));
    }

    @Test
    void whatThePortalSaysIsStoredAndACancelledGstinIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pgst1", "items-terms");
        String suspended = gstin("27EEEEE5555E1Z");
        String cancelled = gstin("27FFFFF6666F1Z");
        String offline = gstin("33GGGGG7777G1Z");
        doReturn(portal(suspended, "SUSPENDED")).when(verifier).lookup(suspended);
        doReturn(portal(cancelled, "CANCELLED")).when(verifier).lookup(cancelled);
        doThrow(new GstinLookupException(Failure.UNAVAILABLE, "provider down")).when(verifier).lookup(offline);

        // Suspended is saved, with the portal's words next to it.
        String res = call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(supplier("Suspended Pharma", suspended, "27")), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(get(SUPPLIERS + "/" + JsonPath.read(res, "$.id")), owner).andExpect(jsonPath("$.profile.gstStatus").value("SUSPENDED"))
                .andExpect(jsonPath("$.profile.gstLegalName").value("Portal Legal Name Ltd"))
                .andExpect(jsonPath("$.profile.gstCheckedAt").value("2026-12-15T10:00:00Z"));

        // Cancelled is refused for a supplier and for a customer, and nothing is saved.
        post422(owner, supplier("Cancelled Pharma", cancelled, "27"), "PARTY_GSTIN_CANCELLED", "gstin");
        call(post(CUSTOMERS).contentType(MediaType.APPLICATION_JSON).content(party("Cancelled Retailer", "RETAILER", "REGULAR", cancelled, "27", "[]")), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_GSTIN_CANCELLED"));
        Integer saved = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from party where gstin = ?", Integer.class, cancelled));
        assertThat(saved).isZero();

        // The portal being down never blocks a save: no status is stored.
        String down = call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(supplier("Offline Pharma", offline, "33")), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(get(SUPPLIERS + "/" + JsonPath.read(down, "$.id")), owner).andExpect(jsonPath("$.profile.gstStatus").doesNotExist());

        // Another business sees none of it.
        SignedUp other = CrossTenantSupport.signUp(mvc, "pgst2", "items-terms");
        call(get(SUPPLIERS + "/" + JsonPath.read(res, "$.id")), other).andExpect(status().isNotFound());
    }

    private void post422(SignedUp who, String body, String code, String field) throws Exception {
        call(post(SUPPLIERS).contentType(MediaType.APPLICATION_JSON).content(body), who)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.field").value(field));
    }

    private static String supplier(String name, String gstin, String state) {
        return party(name, "DISTRIBUTOR", "REGULAR", gstin, state, licences());
    }

    private static String licences() {
        return "[{\"kind\":\"DRUG\",\"form\":\"20B\",\"number\":\"DL-SYN-001\",\"validFrom\":\"2024-01-01\",\"validTo\":\"2030-12-31\"},"
                + "{\"kind\":\"FSSAI\",\"number\":\"12345678901234\",\"validTo\":\"2030-12-31\"}]";
    }

    private static String licence(String kind, String form, String number, String from, String to) {
        return "[{\"kind\":\"%s\",\"form\":%s,\"number\":\"%s\",\"validFrom\":\"%s\",\"validTo\":\"%s\"}]".formatted(kind,
                form == null ? "null" : "\"" + form + "\"", number, from, to);
    }

    /** A complete, valid body; the billing address is in {@code state}. Tests change one thing with replace(). */
    private static String party(String name, String kind, String registration, String gstin, String state, String licences) {
        String pin = "27".equals(state) ? "400001" : "600001";
        return """
                {"code":null,"name":"%s","printName":null,"kind":"%s","registrationType":"%s","gstin":%s,
                 "rateMode":"EXCLUSIVE","creditDays":30,"creditLimit":"250000.50",
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","designation":"Owner","email":"Primary@Example.test","mobile":"9876543210","officeNo":null},
                             {"type":"ORDERS","person":"Orders Person","designation":null,"email":null,"mobile":null,"officeNo":"044 2345 6789"}],
                 "addresses":[{"type":"BILLING","name":"Head office","line1":"1 Example Street","line2":null,"pincode":"%s","stateCode":"%s","district":"Example District","city":"Example City"},
                              {"type":"GODOWN","name":"Godown","line1":"2 Example Lane","line2":null,"pincode":"%s","stateCode":"%s","district":null,"city":"Example City"}],
                 "licences":%s}"""
                .formatted(name, kind, registration, gstin == null ? "null" : "\"" + gstin + "\"", pin, state, pin, state,
                        licences);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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
