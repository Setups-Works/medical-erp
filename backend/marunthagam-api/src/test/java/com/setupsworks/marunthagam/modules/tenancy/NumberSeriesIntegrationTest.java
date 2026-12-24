package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade.IssuedNumber;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Number series (/admin/number-series, PLT-05) and its allocator on PostgreSQL 17: create / list / filter / edit,
 * If-Match, the 16-character rule in the service and in the database, prefix and padding locked after the first
 * number, the next value never lowered, duplicates, field errors all at once, audit, permission, cross-tenant
 * isolation, and the allocator under real concurrency and rollback. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class NumberSeriesIntegrationTest {

    private static final String URL = "/api/v1/number-series";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    NumberSeriesFacade numbers;

    @Autowired
    PlatformTransactionManager txManager;

    @MockitoBean
    EmailSender emailSender;

    /** A tenant's company data: two branches and two financial years (2026-27 and 2025-26). */
    record Books(UUID branch, UUID branch2, UUID fy, UUID fyOld) {
    }

    @Test
    void seriesRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "nsowner", "items-terms");
        Books books = seedBooks(owner);

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        // Options: branches, years labelled "2026-27", document types from the platform list, the limit.
        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.financialYears[0].label").value("2026-27"))
                .andExpect(jsonPath("$.financialYears[1].label").value("2025-26"))
                .andExpect(jsonPath("$.documentTypes[?(@.code == 'INV')].label").value("Sales invoice"))
                // Platform document types plus PO, GRN, ADJ, PAY and later transaction types (RCT: customer receipts, DC: delivery challans).
                .andExpect(jsonPath("$.documentTypes.length()").value(33))
                .andExpect(jsonPath("$.maxLength").value(16));

        // Create: prefix trimmed and upper-cased, padding kept, start defaults to 1, preview as it will print.
        String res = postJson(owner, create(books.branch(), "INV", books.fy(), " am/ ".trim(), 6, null))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.prefix").value("AM/")).andExpect(jsonPath("$.nextValue").value(1))
                .andExpect(jsonPath("$.preview").value("AM//26-27/000001"))
                .andExpect(jsonPath("$.docTypeLabel").value("Sales invoice"))
                .andExpect(jsonPath("$.fyLabel").value("2026-27")).andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.deviceId").doesNotExist()).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.locked").value(false)).andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        UUID inv = UUID.fromString(JsonPath.read(res, "$.id"));
        UUID pur = UUID.fromString(JsonPath.read(postJson(owner, create(books.branch(), "pur", books.fy(), "pu", 4, 25L))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.docType").value("PUR"))
                .andExpect(jsonPath("$.preview").value("PU/26-27/0025")).andReturn().getResponse().getContentAsString(),
                "$.id"));
        postJson(owner, create(books.branch2(), "INV", books.fy(), "BR2", 6, null)).andExpect(status().isCreated());
        postJson(owner, create(books.branch(), "INV", books.fyOld(), "AM", 6, null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.preview").value("AM/25-26/000001"));

        // 16 characters: prefix + '/' + yy-yy + '/' + digits. 3 + 7 + 6 = 16 is fine, 17 is not.
        postJson(owner, create(books.branch(), "SR", books.fy(), "SRT", 6, null)).andExpect(status().isCreated());
        postJson(owner, create(books.branch(), "PR", books.fy(), "PRT", 7, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_TOO_LONG"));
        postJson(owner, create(books.branch(), "PR", books.fy(), "ABCDEFGHIJ", 9, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_TOO_LONG"));
        // The start must fit the digits.
        postJson(owner, create(books.branch(), "PR", books.fy(), "PRT", 2, 100L)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE"));

        // One series per branch + type + year; one prefix per tenant + year.
        postJson(owner, create(books.branch(), "INV", books.fy(), "OTH", 6, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_EXISTS"));
        postJson(owner, create(books.branch(), "CN", books.fy(), "pu", 6, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_PREFIX_TAKEN"));

        // References: another tenant's / unknown branch, year, unknown document type.
        postJson(owner, create(UUID.randomUUID(), "CN", books.fy(), "CN", 6, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));
        postJson(owner, create(books.branch(), "CN", UUID.randomUUID(), "CN", 6, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_FY_NOT_FOUND"));
        postJson(owner, create(books.branch(), "XYZ", books.fy(), "CN", 6, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_DOC_TYPE_UNKNOWN"));

        // Field errors, all at once.
        postJson(owner, "{\"prefix\":\"a_b\",\"padding\":0,\"startValue\":0}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(6))
                .andExpect(jsonPath("$.errors[?(@.field == 'prefix')].message")
                        .value("Use up to 10 letters, digits, hyphens or slashes."))
                .andExpect(jsonPath("$.errors[?(@.field == 'branchId')].code").value("NOT_NULL"))
                .andExpect(jsonPath("$.errors[?(@.field == 'padding')].code").value("MIN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'startValue')].code").value("MIN"));
        postJson(owner, create(books.branch(), "CN", books.fy(), "ABCDEFGHIJK", 10, null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(2));

        // List: filters and paging, newest year first.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.items[4].fyLabel").value("2025-26"));
        call(get(URL + "?branchId=" + books.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].prefix").value("BR2"));
        call(get(URL + "?docType=inv"), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(URL + "?fyId=" + books.fyOld()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?size=2&page=2"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "?size=500"), owner).andExpect(status().isBadRequest());

        // Update under If-Match; unchanged save keeps the version and writes no audit entry.
        putJson(owner, pur, 0, "{\"prefix\":\"pb\",\"padding\":5,\"nextValue\":30,\"active\":true}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.prefix").value("PB")).andExpect(jsonPath("$.preview").value("PB/26-27/00030"));
        long auditBefore = count(owner, "select count(*) from audit_log where entity_type = 'NUMBER_SERIES'");
        putJson(owner, pur, 1, "{\"prefix\":\" PB \",\"padding\":5,\"nextValue\":30,\"active\":true}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'NUMBER_SERIES'"))
                .isEqualTo(auditBefore);
        putJson(owner, pur, 0, "{\"prefix\":\"PB\",\"padding\":5,\"nextValue\":31,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + pur).contentType(MediaType.APPLICATION_JSON)
                .content("{\"prefix\":\"PB\",\"padding\":5,\"nextValue\":31,\"active\":true}"), owner)
                .andExpect(status().isPreconditionRequired());

        // Prefix rules on update: taken by another series; the 16-character limit; active is required.
        putJson(owner, pur, 1, "{\"prefix\":\"AM/\",\"padding\":5,\"nextValue\":30,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_PREFIX_TAKEN"));
        putJson(owner, pur, 1, "{\"prefix\":\"PB\",\"padding\":9,\"nextValue\":30,\"active\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_TOO_LONG"));
        putJson(owner, pur, 1, "{\"prefix\":\"PB\",\"padding\":5,\"nextValue\":30}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("active"));

        // The next number can go up and never down (before or after anything was issued).
        putJson(owner, pur, 1, "{\"prefix\":\"PB\",\"padding\":5,\"nextValue\":100,\"active\":true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        putJson(owner, pur, 2, "{\"prefix\":\"PB\",\"padding\":5,\"nextValue\":99,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_NEXT_LOWER"));

        // Once a number is issued, prefix and padding are locked; the next value can still be raised.
        IssuedNumber first = issue(owner, books.branch(), "INV", books.fy());
        assertThat(first.number()).isEqualTo("AM//26-27/000001");
        call(get(URL + "?docType=INV&branchId=" + books.branch() + "&fyId=" + books.fy()), owner)
                .andExpect(jsonPath("$.items[0].locked").value(true)).andExpect(jsonPath("$.items[0].nextValue").value(2));
        putJson(owner, inv, 0, "{\"prefix\":\"NEW\",\"padding\":6,\"nextValue\":2,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_LOCKED"));
        putJson(owner, inv, 0, "{\"prefix\":\"AM/\",\"padding\":7,\"nextValue\":2,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_LOCKED"));
        putJson(owner, inv, 0, "{\"prefix\":\"AM/\",\"padding\":6,\"nextValue\":1,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_NEXT_LOWER"));
        // Issuing is not an edit: the version stays 0 and the page's If-Match still works.
        putJson(owner, inv, 0, "{\"prefix\":\"AM/\",\"padding\":6,\"nextValue\":500,\"active\":true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.preview").value("AM//26-27/000500"));

        // Inactive series can't issue; making it active again can (never deleted).
        putJson(owner, inv, 1, "{\"prefix\":\"AM/\",\"padding\":6,\"nextValue\":500,\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));
        assertThatThrownBy(() -> issue(owner, books.branch(), "INV", books.fy())).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TENANCY_NUMBER_SERIES_INACTIVE");
        putJson(owner, inv, 2, "{\"prefix\":\"AM/\",\"padding\":6,\"nextValue\":500,\"active\":true}").andExpect(status().isOk());
        assertThat(issue(owner, books.branch(), "INV", books.fy()).number()).isEqualTo("AM//26-27/000500");

        call(put(URL + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"prefix\":\"ZZ\",\"padding\":6,\"nextValue\":1,\"active\":true}"), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_NOT_FOUND"));

        // Audit: creates and real updates with before / after of what changed only.
        String before = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select before::text from audit_log where entity_type = 'NUMBER_SERIES' and action = 'UPDATE' "
                        + "and entity_id = ? order by at limit 1", String.class, pur.toString()));
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'NUMBER_SERIES' and action = 'UPDATE' "
                        + "and entity_id = ? order by at limit 1", String.class, pur.toString()));
        assertThat(before).contains("\"prefix\": \"PU\"").contains("\"padding\": 4").doesNotContain("active");
        assertThat(after).contains("\"prefix\": \"PB\"").contains("\"padding\": 5");
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'NUMBER_SERIES' and action = 'CREATE'"))
                .isEqualTo(5);

        // The database holds the shape too (backstop to the service).
        assertDbRejects(owner, "update number_series set prefix = 'am' where id = ?", inv);
        assertDbRejects(owner, "update number_series set prefix = 'A_B' where id = ?", inv);
        assertDbRejects(owner, "update number_series set padding = 0 where id = ?", inv);
        assertDbRejects(owner, "update number_series set padding = 10 where id = ?", pur);
        assertDbRejects(owner, "update number_series set next_value = 0 where id = ?", inv);
        assertDbRejects(owner, "update number_series set prefix = 'ABCDEFGHIJ' where id = ?", pur); // 10 + 7 + 5 > 16
        assertDbRejects(owner, "update number_series set padding = 8 where id = ?", pur); // 2 + 7 + 8 > 16
        assertDbRejects(owner, "update number_series set next_value = 100001 where id = ?", pur); // past 5 digits (100000 = used up)
        assertDbRejects(owner, "update number_series set prefix = 'AM/' where id = ?", pur); // same text, same year
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "nsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "nsb", "items-terms");
        Books booksA = seedBooks(a);
        Books booksB = seedBooks(b);
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, create(booksA.branch(), "INV", booksA.fy(), "AM", 6, null))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Another tenant sees none of it, can't change it, can't point at its branch, and may reuse the prefix.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?branchId=" + booksA.branch()), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b).andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.branches[?(@.id == '" + booksA.branch() + "')]").isEmpty());
        putJson(b, idA, 0, "{\"prefix\":\"HACK\",\"padding\":6,\"nextValue\":1,\"active\":true}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_NOT_FOUND"));
        postJson(b, create(booksA.branch(), "PUR", booksB.fy(), "PU", 6, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));
        postJson(b, create(booksB.branch(), "INV", booksA.fy(), "AM", 6, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_FY_NOT_FOUND"));
        postJson(b, create(booksB.branch(), "INV", booksB.fy(), "AM", 6, null)).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));
        // The allocator is tenant-scoped too: B can't take A's numbers.
        assertThatThrownBy(() -> issue(b, booksA.branch(), "INV", booksA.fy())).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TENANCY_NUMBER_SERIES_MISSING");
        // The database refuses a series pointing at another tenant's branch (composite foreign key).
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at,
                                           updated_at)
                values (?, ?, ?, 'CN', ?, 'XX', 6, now(), now())""", Uuids.v7(), a.tenantId(), booksB.branch(),
                booksA.fy()))).isInstanceOf(Exception.class);

        // Only the owner has tenancy.numbering.manage: other roles get 403 on every endpoint.
        String manager = staffBearer(a, "BRANCH_MANAGER");
        String body = create(booksA.branch(), "PUR", booksA.fy(), "PU", 6, null);
        mvc.perform(get(URL).header("Authorization", manager)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL + "/options").header("Authorization", manager)).andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(put(URL + "/" + idA).header("Authorization", manager).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"prefix\":\"AM\",\"padding\":6,\"nextValue\":1,\"active\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        call(get(URL), a).andExpect(status().isOk());
    }

    @Test
    void allocatorIsAtomicConsecutiveAndRollsBack() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "nsalloc", "items-terms");
        Books books = seedBooks(owner);
        postJson(owner, create(books.branch(), "INV", books.fy(), "AM", 6, null)).andExpect(status().isCreated());

        // Not inside a transaction: refused (the number must live and die with the caller's document).
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> numbers.next(books.branch(), "INV", books.fy(), null)))
                .isInstanceOf(IllegalTransactionStateException.class);

        // 20 threads at once: exactly 1..20, no duplicates, no gaps.
        ExecutorService pool = Executors.newFixedThreadPool(20);
        try {
            List<Callable<IssuedNumber>> jobs = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                jobs.add(() -> issue(owner, books.branch(), "INV", books.fy()));
            }
            List<Long> sequences = new ArrayList<>();
            List<String> printed = new ArrayList<>();
            for (Future<IssuedNumber> f : pool.invokeAll(jobs)) {
                IssuedNumber n = f.get();
                sequences.add(n.sequence());
                printed.add(n.number());
            }
            assertThat(sequences).containsExactlyInAnyOrderElementsOf(java.util.stream.LongStream.rangeClosed(1, 20)
                    .boxed().toList());
            assertThat(printed).doesNotHaveDuplicates().allMatch(s -> s.matches("AM/26-27/0000(0[1-9]|1[0-9]|20)"));
        } finally {
            pool.shutdownNow();
        }
        assertThat(count(owner, "select next_value from number_series")).isEqualTo(21);
        assertThat(count(owner, "select issued_count from number_series")).isEqualTo(20);

        // A rolled-back document gives its number back.
        TransactionTemplate tx = new TransactionTemplate(txManager);
        long rolledBack = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> tx.execute(status -> {
            IssuedNumber n = numbers.next(books.branch(), "INV", books.fy(), null);
            status.setRollbackOnly();
            return n.sequence();
        }));
        assertThat(rolledBack).isEqualTo(21);
        assertThat(issue(owner, books.branch(), "INV", books.fy()).sequence()).isEqualTo(21);

        // Missing series: clear business error.
        assertThatThrownBy(() -> issue(owner, books.branch(), "PUR", books.fy())).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TENANCY_NUMBER_SERIES_MISSING");
        assertThatThrownBy(() -> issue(owner, books.branch(), "INV", books.fy(), UUID.randomUUID()))
                .isInstanceOf(MarunthagamException.class).extracting(e -> ((MarunthagamException) e).code())
                .isEqualTo("TENANCY_NUMBER_SERIES_MISSING");

        // A series runs out when its digits do (1 digit: 1..9), never printing a longer number.
        postJson(owner, create(books.branch(), "RCPT", books.fy(), "R", 1, 8L)).andExpect(status().isCreated());
        assertThat(issue(owner, books.branch(), "RCPT", books.fy()).number()).isEqualTo("R/26-27/8");
        assertThat(issue(owner, books.branch(), "RCPT", books.fy()).number()).isEqualTo("R/26-27/9");
        assertThatThrownBy(() -> issue(owner, books.branch(), "RCPT", books.fy())).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("TENANCY_NUMBER_SERIES_EXHAUSTED");
    }

    // ---------------------------------------------------------------- helpers

    private IssuedNumber issue(SignedUp who, UUID branch, String docType, UUID fy) {
        return issue(who, branch, docType, fy, null);
    }

    /** One number in its own transaction, as a posting service would take it. */
    private IssuedNumber issue(SignedUp who, UUID branch, String docType, UUID fy, UUID device) {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> tx.execute(status -> numbers.next(branch, docType, fy, device)));
    }

    /** Company, two branches and two financial years straight into the tables (the onboarding API is not the point). */
    private Books seedBooks(SignedUp who) {
        UUID company = Uuids.v7();
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            branch(who, company, books.branch(), "Main shop", "MAIN", true);
            branch(who, company, books.branch2(), "Second shop", "SECOND", false);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2025-04-01', date '2026-03-31', date '2025-04-01', now(), now())""",
                    books.fyOld(), who.tenantId(), company);
            return null;
        });
        return books;
    }

    private void branch(SignedUp who, UUID company, UUID id, String name, String code, boolean head) {
        jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, name, code, head);
    }

    private static String create(UUID branch, String docType, UUID fy, String prefix, int padding, Long start) {
        return "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":%d%s}"
                .formatted(branch, docType, fy, prefix, padding, start == null ? "" : ",\"startValue\":" + start);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void assertDbRejects(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(Exception.class);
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
