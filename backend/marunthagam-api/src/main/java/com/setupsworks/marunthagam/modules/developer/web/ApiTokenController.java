package com.setupsworks.marunthagam.modules.developer.web;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import com.setupsworks.marunthagam.modules.developer.service.ApiTokenService;
import com.setupsworks.marunthagam.modules.developer.service.ApiTokenService.Token;
import com.setupsworks.marunthagam.modules.developer.service.ApiTokenService.TokenRefused;
import com.setupsworks.marunthagam.security.ApiClientGate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where a program exchanges its key for a token (RFC 6749 §4.4). Answers and errors have the shape of that standard, not
 * Marunthagam's Problem Details, so ordinary OAuth libraries work.
 */
@RestController
@RequestMapping(path = "/api/v1/oauth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "API keys")
class ApiTokenController {

    private final ApiTokenService service;

    ApiTokenController(ApiTokenService service) {
        this.service = service;
    }

    @Operation(operationId = "issueApiToken", summary = "Get a token with an API key",
            description = "Form fields: grant_type=client_credentials, and client_id and client_secret unless they are in a Basic Authorization header. scope is optional.")
    @ApiResponse(responseCode = "200", description = "A token for the Authorization: Bearer header")
    @ApiResponse(responseCode = "400", description = "unsupported_grant_type, invalid_scope, unauthorized_client")
    @ApiResponse(responseCode = "401", description = "invalid_client")
    @SecurityRequirements
    @PostMapping(path = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    ResponseEntity<Token> token(@RequestParam(name = "grant_type", required = false) String grantType,
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "client_secret", required = false) String clientSecret,
            @RequestParam(required = false) String scope,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            HttpServletRequest request) {
        String id = clientId;
        String secret = clientSecret;
        if (authorization != null && authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            String[] pair = decode(authorization.substring(6).trim()).split(":", 2);
            id = pair[0];
            secret = pair.length == 2 ? pair[1] : null;
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.issue(grantType, id, secret, scope, ApiClientGate.clientIp(request)));
    }

    @ExceptionHandler(TokenRefused.class)
    ResponseEntity<Map<String, String>> refused(TokenRefused e) {
        boolean unknown = "invalid_client".equals(e.error());
        var answer = ResponseEntity.status(unknown ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_REQUEST)
                .cacheControl(CacheControl.noStore());
        if (unknown) {
            answer.header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"Marunthagam API\"");
        }
        return answer.contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("error", e.error(), "error_description", e.getMessage()));
    }

    private static String decode(String basic) {
        try {
            return new String(Base64.getDecoder().decode(basic), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
