package com.setupsworks.meno.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * A query parameter outside its bounds on a {@code @Validated} controller is a 400 Problem with per-parameter
 * {@code errors[]}, not a 500 (ConstraintViolationException from method validation). Uses two real endpoints.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=cv-terms"
})
@AutoConfigureMockMvc
class ConstraintViolationProblemTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void outOfRangeParametersAreA400ProblemWithFieldErrors() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cv", "cv-terms");

        mvc.perform(get("/api/v1/admin/users?size=500&page=-1").header("Authorization", owner.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.type").value("https://meno.app/problems/common-validation-failed"))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'size')].code").value("MAX"))
                .andExpect(jsonPath("$.errors[?(@.field == 'page')].code").value("MIN"));

        mvc.perform(get("/api/v1/audit-events?size=0").header("Authorization", owner.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));

        // Valid values still work.
        mvc.perform(get("/api/v1/admin/users?size=200").header("Authorization", owner.bearer()))
                .andExpect(status().isOk());
    }
}
