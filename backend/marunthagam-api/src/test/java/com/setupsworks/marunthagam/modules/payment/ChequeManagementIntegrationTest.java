package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Cheque management (ACC-16): formats, books, leaves, issuing with idempotency, clear / cancel / void, the register, the print data, validation, permissions and cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms",
        "meno.payment.vault.wrapping-keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=", "meno.payment.vault.key-id=k1" })
@AutoConfigureMockMvc
class ChequeManagementIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void booksLeavesIssueClearCancelVoidAndTheRegisterStayInsideTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "chequea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "chequeb", "items-terms");
        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        String bank = bank(a, "123456789012");

        // Formats: the platform's two layouts become the business's own on first use; a new one is validated and unique by name.
        String formats = call(get("/api/v1/cheque-formats"), a).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2)).andReturn().getResponse().getContentAsString();
        String format = JsonPath.read(formats, "$[0].id");
        call(get("/api/v1/cheque-formats"), a).andExpect(jsonPath("$.length()").value(2));
        String body = "{\"name\":\"Branch leaf\",\"widthMm\":\"200\",\"heightMm\":\"90\",\"dateX\":\"150\",\"dateY\":\"10\",\"payeeX\":\"30\",\"payeeY\":\"28\",\"wordsX\":\"30\",\"wordsY\":\"40\",\"amountX\":\"150\",\"amountY\":\"38\",\"crossingX\":\"20\",\"crossingY\":\"8\",\"dateFormat\":\"DD-MM-YYYY\"}";
        send(post("/api/v1/cheque-formats"), a, body).andExpect(status().isCreated()).andExpect(jsonPath("$.dateFormat").value("DD-MM-YYYY"));
        send(post("/api/v1/cheque-formats"), a, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHEQUE_FORMAT_NAME_TAKEN"));
        send(post("/api/v1/cheque-formats"), a, body.replace("\"name\":\"Branch leaf\"", "\"name\":\"Wide\"").replace("\"widthMm\":\"200\"", "\"widthMm\":\"5\"")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_FORMAT_SIZE_INVALID"));
        send(post("/api/v1/cheque-formats"), a, body.replace("\"name\":\"Branch leaf\"", "\"name\":\"Late\"").replace("\"dateX\":\"150\"", "\"dateX\":\"250\"")).andExpect(status().isBadRequest());
        send(post("/api/v1/cheque-formats"), a, body.replace("\"name\":\"Branch leaf\"", "\"name\":\"Odd\"").replace("DD-MM-YYYY", "YYYY")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_FORMAT_DATE_INVALID"));

        // A book: validation, then 5 leaves 000101..000105.
        String book = "{\"bankAccountId\":\"%s\",\"formatId\":\"%s\",\"fromNo\":101,\"toNo\":105}".formatted(bank, format);
        send(post("/api/v1/cheque-books"), a, book.replace("\"toNo\":105", "\"toNo\":50")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_BOOK_RANGE_INVALID"));
        send(post("/api/v1/cheque-books"), a, book.replace("\"toNo\":105", "\"toNo\":900")).andExpect(status().isBadRequest());
        send(post("/api/v1/cheque-books"), a, book.replace(bank, UUID.randomUUID().toString())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_BOOK_BANK_INVALID"));
        send(post("/api/v1/cheque-books"), a, book.replace(format, UUID.randomUUID().toString())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_BOOK_FORMAT_INVALID"));
        String created = send(post("/api/v1/cheque-books"), a, book).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.book.fromNo").value("000101")).andExpect(jsonPath("$.book.leaves").value(5))
                .andExpect(jsonPath("$.book.unused").value(5)).andExpect(jsonPath("$.book.nextLeaf").value("000101")).andReturn().getResponse().getContentAsString();
        String bookId = JsonPath.read(created, "$.book.id");
        send(post("/api/v1/cheque-books"), a, book.replace("\"fromNo\":101", "\"fromNo\":105").replace("\"toNo\":105", "\"toNo\":110")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHEQUE_BOOK_RANGE_TAKEN"));

        // Issue: validation, then leaf 000101; the same key returns the same cheque; the next goes to 000102; a named leaf works.
        String issue = "{\"payee\":\"Sample Distributors\",\"amount\":\"1250.50\",\"chequeDate\":\"%s\",\"memo\":\"Invoice 12\"}".formatted(today);
        String url = "/api/v1/cheque-books/" + bookId + "/issue";
        send(post(url), a, issue.replace("1250.50", "0")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_AMOUNT_INVALID"));
        send(post(url), a, issue.replace("1250.50", "12.345")).andExpect(status().isBadRequest());
        send(post(url), a, issue.replace("Sample Distributors", " ")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_PAYEE_INVALID"));
        send(post(url), a, issue.replace(today, "2020-01-01")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_DATE_INVALID"));
        send(post(url), a, issue.replace(today, LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(400).toString())).andExpect(status().isBadRequest());
        send(post(url), a, issue.replace("\"memo\"", "\"supplierPaymentId\":\"" + UUID.randomUUID() + "\",\"memo\"")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_PAYMENT_INVALID"));
        UUID key = UUID.randomUUID();
        String first = mvc.perform(post(url).header("Authorization", a.bearer()).header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON).content(issue)).andExpect(status().isCreated()).andExpect(jsonPath("$.number").value("000101"))
                .andExpect(jsonPath("$.status").value("ISSUED")).andExpect(jsonPath("$.amount").value("1250.50")).andExpect(jsonPath("$.bankName").value("Sample Bank")).andExpect(jsonPath("$.accountLast4").value("9012")).andReturn().getResponse().getContentAsString();
        mvc.perform(post(url).header("Authorization", a.bearer()).header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON).content(issue)).andExpect(status().isOk()).andExpect(jsonPath("$.number").value("000101"));
        String second = send(post(url), a, issue.replace("Sample Distributors", "Second Payee")).andExpect(status().isCreated()).andExpect(jsonPath("$.number").value("000102")).andReturn().getResponse().getContentAsString();
        String named = send(post(url), a, issue.replace("{", "{\"leafNo\":105,")).andExpect(status().isCreated()).andExpect(jsonPath("$.number").value("000105")).andReturn().getResponse().getContentAsString();
        send(post(url), a, issue.replace("{", "{\"leafNo\":105,")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CHEQUE_LEAF_UNAVAILABLE"));
        String id1 = JsonPath.read(first, "$.id");
        String id2 = JsonPath.read(second, "$.id");
        String id5 = JsonPath.read(named, "$.id");

        // Clear, cancel and void follow the states under If-Match; reasons are required; a number is never reused.
        call(post("/api/v1/cheque-leaves/" + id1 + "/clear"), a).andExpect(status().isPreconditionRequired());
        act(a, id1, "clear", 9, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        act(a, id1, "clear", 1, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLEARED"));
        act(a, id1, "cancel", 2, "{\"reason\":\"x\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHEQUE_LEAF_STATE"));
        act(a, id2, "cancel", 1, "{\"reason\":\" \"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_REASON_INVALID"));
        act(a, id2, "cancel", 1, "{\"reason\":\"Payee asked for another\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.reason").value("Payee asked for another"));
        String detail = call(get("/api/v1/cheque-books/" + bookId), a).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id3 = JsonPath.<List<String>>read(detail, "$.leaves[?(@.number == '000103')].id").getFirst();
        act(a, id3, "void", 0, "{\"reason\":\"Spoiled in printing\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOID"));
        act(a, id3, "void", 1, "{\"reason\":\"again\"}").andExpect(status().isConflict());
        send(post(url), a, issue).andExpect(status().isCreated()).andExpect(jsonPath("$.number").value("000104"));
        send(post(url), a, issue).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHEQUE_BOOK_FULL"));
        call(get("/api/v1/cheque-books"), a).andExpect(jsonPath("$[0].unused").value(0)).andExpect(jsonPath("$[0].issued").value(2)).andExpect(jsonPath("$[0].cleared").value(1)).andExpect(jsonPath("$[0].cancelled").value(1)).andExpect(jsonPath("$[0].voided").value(1))
                .andExpect(jsonPath("$[0].nextLeaf").doesNotExist());

        // Print data: the layout and the account holder; an unused or void leaf can't be printed.
        call(get("/api/v1/cheque-leaves/" + id5 + "/print"), a).andExpect(status().isOk()).andExpect(jsonPath("$.leaf.number").value("000105")).andExpect(jsonPath("$.format.widthMm").exists()).andExpect(jsonPath("$.holderName").value("Sample Holder"));
        call(get("/api/v1/cheque-leaves/" + id3 + "/print"), a).andExpect(status().isConflict());

        // The register: every leaf that is not unused, filters, summary.
        call(get("/api/v1/cheques"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.issued").value(2)).andExpect(jsonPath("$.cleared").value(1)).andExpect(jsonPath("$.cancelled").value(1))
                .andExpect(jsonPath("$.outstandingAmount").value("2501.00"));
        call(get("/api/v1/cheques?status=CLEARED"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get("/api/v1/cheques?q=second"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get("/api/v1/cheques?q=000105"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get("/api/v1/cheques?status=NOPE"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHEQUE_STATUS_INVALID"));
        call(get("/api/v1/cheques?q=a"), a).andExpect(status().isBadRequest());
        call(get("/api/v1/cheques?from=2026-12-31&to=2026-01-01"), a).andExpect(status().isBadRequest());
        call(get("/api/v1/cheques?bookId=" + bookId + "&size=1&page=1"), a).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(5));

        // Closing a book; nothing is deleted.
        String etag = "\"" + JsonPath.<Integer>read(call(get("/api/v1/cheque-books/" + bookId), a).andReturn().getResponse().getContentAsString(), "$.book.version") + "\"";
        mvc.perform(post("/api/v1/cheque-books/" + bookId + "/close").header("Authorization", a.bearer()).header("If-Match", etag)).andExpect(status().isOk()).andExpect(jsonPath("$.book.status").value("CLOSED"));
        call(get("/api/v1/cheque-books?status=ACTIVE"), a).andExpect(jsonPath("$.length()").value(0));
        assertThat(JsonPath.<Integer>read(call(get("/api/v1/cheque-books?status=CLOSED"), a).andReturn().getResponse().getContentAsString(), "$.length()")).isEqualTo(1);

        // Another business sees and changes nothing.
        call(get("/api/v1/cheque-books/" + bookId), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHEQUE_BOOK_NOT_FOUND"));
        call(get("/api/v1/cheque-books"), b).andExpect(jsonPath("$.length()").value(0));
        call(get("/api/v1/cheques"), b).andExpect(jsonPath("$.totalItems").value(0));
        act(b, id1, "clear", 2, null).andExpect(status().isNotFound());
        call(get("/api/v1/cheque-leaves/" + id1 + "/print"), b).andExpect(status().isNotFound());
        send(post("/api/v1/cheque-books/" + bookId + "/issue"), b, issue).andExpect(status().isNotFound());
        send(post("/api/v1/cheque-books"), b, book).andExpect(status().isBadRequest());
    }

    private String bank(SignedUp who, String number) throws Exception {
        String res = send(post("/api/v1/bank-accounts"), who, "{\"holderName\":\"Sample Holder\",\"ifsc\":\"ABCD0123456\",\"bankName\":\"Sample Bank\",\"branchName\":\"Main\",\"accountNumber\":\"%s\",\"confirmAccountNumber\":\"%s\"}".formatted(number, number))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private ResultActions act(SignedUp who, String id, String action, long version, String json) throws Exception {
        MockHttpServletRequestBuilder r = post("/api/v1/cheque-leaves/" + id + "/" + action).header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"");
        return mvc.perform(json == null ? r : r.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions send(MockHttpServletRequestBuilder req, SignedUp who, String json) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
