package com.setupsworks.marunthagam.modules.auth.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.auth.service.AuthService;
import com.setupsworks.marunthagam.modules.auth.service.CounterSwitchService;
import com.setupsworks.marunthagam.modules.identity.api.CounterPins;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Fast user switch at a counter computer (PLT-10). Needs a signed-in session and the registered device's X-Meno-Device. */
@RestController
@RequestMapping(path = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Auth")
class CounterSwitchController {

    private static final String DEVICE_HEADER = "X-Meno-Device";

    record SwitchUserRequest(@NotNull UUID userId, @NotBlank(message = "Enter the PIN.") @Size(max = 32) @Pattern(regexp = "[0-9]*", message = "Use digits only.") String pin) {
    }

    @Schema(name = "CounterPinPeople")
    record People(List<CounterPins.Person> items) {
    }

    private final AuthService authService;
    private final CounterSwitchService counter;
    private final SessionResponses responses;

    CounterSwitchController(AuthService authService, CounterSwitchService counter, SessionResponses responses) {
        this.authService = authService;
        this.counter = counter;
        this.responses = responses;
    }

    @Operation(summary = "Who can be switched to", description = "Active people of this business with a counter PIN.")
    @ApiResponse(responseCode = "200", description = "People, by name")
    @ApiResponse(responseCode = "403", description = "AUTH_COUNTER_DEVICE_REQUIRED")
    @GetMapping("/switch-users")
    People people(@AuthenticationPrincipal Jwt jwt, @RequestHeader(name = DEVICE_HEADER, required = false) String device) {
        requirePerson(jwt);
        return new People(counter.people(device));
    }

    @Operation(summary = "Switch user with a counter PIN", description = "Signs the chosen person in exactly like sign-in (access token and meno_refresh cookie) and ends this computer's earlier session.")
    @ApiResponse(responseCode = "200", description = "Signed in as the chosen person")
    @ApiResponse(responseCode = "400", description = "AUTH_PIN_INVALID (also for a person without a PIN or of another business)")
    @ApiResponse(responseCode = "403", description = "AUTH_COUNTER_DEVICE_REQUIRED, AUTH_ACCOUNT_DISABLED, AUTH_PIN_NOT_ALLOWED or AUTH_SSO_REQUIRED")
    @ApiResponse(responseCode = "423", description = "AUTH_PIN_LOCKED")
    @PostMapping("/switch-user")
    ResponseEntity<SessionResponses.TokenResponse> switchUser(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SwitchUserRequest request,
            @RequestHeader(name = DEVICE_HEADER, required = false) String device, @CookieValue(name = SessionResponses.REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletRequest http) {
        requirePerson(jwt);
        return responses.withRefreshCookie(authService.switchUser(TenantContext.userId().orElseThrow(), request.userId(), request.pin(), device, refreshToken,
                SessionResponses.clientInfo(http)), HttpStatus.OK);
    }

    /** A support session or an API key is not a person at the counter. */
    private static void requirePerson(Jwt jwt) {
        if (JwtTokenService.isSupport(jwt) || JwtTokenService.isApiClient(jwt)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You can't do that here.");
        }
    }
}
