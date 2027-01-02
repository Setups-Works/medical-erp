package com.setupsworks.marunthagam.modules.auth.web;

import java.time.Instant;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.auth.domain.SessionChannel;
import com.setupsworks.marunthagam.modules.auth.service.AuthService;
import com.setupsworks.marunthagam.modules.auth.service.AuthService.AuthResult;
import com.setupsworks.marunthagam.modules.auth.service.AuthService.ClientInfo;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The phone app's session (MF-03). The app has no cookie jar to trust, so it gets the refresh token in the body and keeps it in the phone's secure store. Same sign-in, rotation and reuse detection as the
 * web; only the way the token travels differs. Kept apart from {@link AuthController} so a web call can never receive the token: these addresses refuse every browser, and never read or set the cookie.
 */
@RestController
@RequestMapping(path = "/api/v1/auth/app", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Auth app", description = "Sign in, refresh and sign out for the phone app. Browsers are refused (AUTH_APP_ONLY).")
class AppSessionController {

    private static final String PROBLEM = "application/problem+json";

    private final AuthService authService;
    private final SessionResponses responses;

    AppSessionController(AuthService authService, SessionResponses responses) {
        this.authService = authService;
        this.responses = responses;
    }

    @Operation(summary = "Sign in on the phone app", description = "Like /auth/login, with the refresh token in the body and no cookie. idleMinutes is the business's idle limit (0 = none): the app locks after it.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Signed in")
    @ApiResponse(responseCode = "401", description = "AUTH_INVALID_CREDENTIALS, or AUTH_STEP_UP_REQUIRED when this sign-in needs a passkey",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "AUTH_ACCOUNT_DISABLED, AUTH_SSO_REQUIRED, or AUTH_APP_ONLY for a browser",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "423", description = "AUTH_LOCKED after too many wrong passwords",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/login")
    ResponseEntity<AppSessionResponse> login(@Valid @RequestBody AuthController.LoginRequest request, HttpServletRequest http) {
        ClientInfo client = app(http);
        return answer(TenantContext.callAsSystem(() -> authService.login(request.identifier(), request.password(), client)));
    }

    @Operation(summary = "Get a new access token on the phone app", description = "Takes the refresh token from the body, rotates it and returns the next one. Sending an old one again ends the session.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "New tokens issued")
    @ApiResponse(responseCode = "401", description = "AUTH_REFRESH_INVALID (also a browser's token), AUTH_REFRESH_REUSED, AUTH_SESSION_IDLE or AUTH_SESSION_TOO_LONG",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "AUTH_APP_ONLY for a browser",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/refresh")
    ResponseEntity<AppSessionResponse> refresh(@Valid @RequestBody AppRefreshRequest request, HttpServletRequest http) {
        ClientInfo client = app(http);
        return answer(TenantContext.callAsSystem(() -> authService.refresh(request.refreshToken(), client)));
    }

    @Operation(summary = "Sign out on the phone app", description = "Ends the session behind this refresh token.")
    @SecurityRequirements
    @ApiResponse(responseCode = "204", description = "Signed out (also when already signed out)")
    @PostMapping("/logout")
    ResponseEntity<Void> logout(@Valid @RequestBody AppRefreshRequest request, HttpServletRequest http) {
        app(http);
        TenantContext.runAsSystem(() -> authService.logout(request.refreshToken()));
        return ResponseEntity.noContent().build();
    }

    /**
     * Browsers put Origin on every POST and Sec-Fetch-* on every request, and a page's script can't remove either. The phone app sends neither.
     */
    private static ClientInfo app(HttpServletRequest http) {
        if (http.getHeader(HttpHeaders.ORIGIN) != null || http.getHeader("Sec-Fetch-Site") != null || http.getHeader("Sec-Fetch-Mode") != null) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "AUTH_APP_ONLY", "This sign-in is for the phone app. Use the web sign-in page.");
        }
        ClientInfo client = SessionResponses.clientInfo(http);
        return new ClientInfo(client.ip(), client.userAgent(), SessionChannel.APP);
    }

    private ResponseEntity<AppSessionResponse> answer(AuthResult result) {
        var body = responses.body(result.account(), result.accessToken());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new AppSessionResponse(body.accessToken(), body.tokenType(), body.expiresIn(), body.user(), body.licenseCertificate(), result.refreshToken(), result.refreshExpiresAt(),
                        TenantContext.callAsSystem(() -> authService.idleMinutes(result.account().tenantId()))));
    }

    record AppRefreshRequest(@NotBlank @Size(max = 128) String refreshToken) {
    }

    /** The web's TokenResponse plus what only the app may have. */
    record AppSessionResponse(String accessToken, String tokenType, long expiresIn, SessionResponses.UserView user, String licenseCertificate, String refreshToken, Instant refreshExpiresAt, int idleMinutes) {
    }
}
