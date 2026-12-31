package com.setupsworks.marunthagam.modules.auth.web;

import java.net.URI;
import java.time.Duration;

import com.setupsworks.marunthagam.modules.auth.service.SsoFlowService;
import com.setupsworks.marunthagam.modules.auth.service.SsoProperties;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PLT-33: the browser's round trip to the identity provider. No account is signed in until the provider's answer passes. */
@RestController
@RequestMapping("/api/v1/auth/sso")
class SsoController {

    private static final String COOKIE = "meno_sso";

    private final SsoFlowService flow;
    private final SessionResponses responses;
    private final SsoProperties properties;

    SsoController(SsoFlowService flow, SessionResponses responses, SsoProperties properties) {
        this.flow = flow;
        this.responses = responses;
        this.properties = properties;
    }

    @GetMapping("/{key}/start")
    ResponseEntity<Void> start(@PathVariable String key) {
        var start = flow.start(key);
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(start.redirect()))
                .header(HttpHeaders.SET_COOKIE, cookie(start.state(), properties.attemptTtl()).toString()).header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @GetMapping("/oidc/callback")
    ResponseEntity<Void> oidc(@RequestParam(required = false) String code, @RequestParam(required = false) String state,
            @CookieValue(name = COOKIE, required = false) String cookie, HttpServletRequest http) {
        return back(flow.finishOidc(code, state, cookie, SessionResponses.clientInfo(http)));
    }

    @PostMapping(path = "/saml/{key}/acs", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    ResponseEntity<Void> saml(@PathVariable String key, @RequestParam(name = "SAMLResponse", required = false) String response,
            @RequestParam(name = "RelayState", required = false) String relayState, @CookieValue(name = COOKIE, required = false) String cookie, HttpServletRequest http) {
        return back(flow.finishSaml(key, response, relayState, cookie, SessionResponses.clientInfo(http)));
    }

    @GetMapping(path = "/saml/{key}/metadata", produces = "application/samlmetadata+xml")
    String metadata(@PathVariable String key) {
        return flow.metadata(key);
    }

    private ResponseEntity<Void> back(SsoFlowService.Finish finish) {
        var reply = ResponseEntity.status(HttpStatus.SEE_OTHER).header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString()).header(HttpHeaders.CACHE_CONTROL, "no-store");
        if (finish.session() == null) {
            String key = finish.loginKey() == null ? "" : "sso=" + finish.loginKey() + "&";
            return reply.location(URI.create(properties.webBase() + "/login/?" + key + "ssoError=" + finish.errorCode())).build();
        }
        String session = responses.withRefreshCookie(finish.session(), HttpStatus.OK).getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        return reply.header(HttpHeaders.SET_COOKIE, session).location(URI.create(properties.webBase() + "/dashboard/")).build();
    }

    /** SAML comes back as a cross-site form post, which a browser only sends a cookie with when it is SameSite=None and Secure. */
    private ResponseCookie cookie(String value, Duration maxAge) {
        boolean secure = properties.apiBase().startsWith("https:");
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(secure).sameSite(secure ? "None" : "Lax").path("/api/v1/auth/sso").maxAge(maxAge).build();
    }
}
