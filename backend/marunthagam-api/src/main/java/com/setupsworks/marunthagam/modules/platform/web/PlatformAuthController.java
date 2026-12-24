package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Key;
import com.setupsworks.marunthagam.modules.platform.service.PlatformAuthService;
import com.setupsworks.marunthagam.modules.platform.service.PrivilegedAccessService;
import com.setupsworks.marunthagam.modules.platform.service.WebAuthnService;
import com.setupsworks.marunthagam.security.PlatformAccess;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/platform/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform", description = "Marunthagam staff only (ADR-0020). Tenant tokens get 403 here.")
class PlatformAuthController {

    private static final String PROBLEM = "application/problem+json";

    private final PlatformAuthService auth;
    private final PlatformAccess access;
    private final WebAuthnService webauthn;
    private final PrivilegedAccessService privileged;

    PlatformAuthController(PlatformAuthService auth, PlatformAccess access, WebAuthnService webauthn,
            PrivilegedAccessService privileged) {
        this.auth = auth;
        this.access = access;
        this.webauthn = webauthn;
        this.privileged = privileged;
    }

    record PlatformLoginRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String password) {
    }

    record PlatformStaff(UUID id, String email, String fullName, List<String> permissions) {
    }

    /**
     * Signed in ({@code accessToken} set), or waiting for the hardware key ({@code mfaRequired}, answer it at
     * /mfa/verify), or signed in with no rights until a key is registered ({@code enrolmentRequired}).
     */
    record PlatformSession(String accessToken, String tokenType, long expiresIn, Instant expiresAt, PlatformStaff staff,
            boolean mfaRequired, boolean enrolmentRequired, MfaChallenge mfa) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformMfaChallenge")

    record MfaChallenge(UUID challengeId, String challenge, String rpId, List<String> credentialIds, long timeoutSeconds) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformMfaVerifyRequest")

    record MfaVerifyRequest(@NotNull(message = "Missing challenge.") UUID challengeId,
            @NotBlank @Size(max = 2048) String credentialId, @NotBlank @Size(max = 8192) String clientDataJSON,
            @NotBlank @Size(max = 8192) String authenticatorData, @NotBlank @Size(max = 8192) String signature) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformBreakGlassRequest")

    record BreakGlassRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String password,
            @NotBlank(message = "Say why you need the emergency account.") @Size(min = 10, max = 300,
                    message = "Give a reason of 10 to 300 characters.") String reason) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformKeyRequest")

    record KeyRequest(@NotNull(message = "Missing challenge.") UUID challengeId,
            @NotBlank(message = "Name the key.") @Size(max = 60, message = "Use up to 60 characters.") String label,
            @NotBlank @Size(max = 8192) String clientDataJSON, @NotBlank @Size(max = 16384) String attestationObject) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformKeyView")

    record KeyView(UUID id, UUID userId, String staffName, String label, Instant createdAt, Instant lastUsedAt) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformKeyList")

    record KeyList(List<KeyView> items) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformKeyOptions")

    record KeyOptions(UUID challengeId, java.util.Map<String, Object> publicKey) {
    }

    @Operation(summary = "Marunthagam staff sign-in",
            description = "Returns a platform access token (no refresh token: sign in again when it expires). "
                    + "Accepted only by /api/v1/platform/*.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Signed in")
    @ApiResponse(responseCode = "401", description = "PLATFORM_INVALID_CREDENTIALS",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "PLATFORM_ACCOUNT_DISABLED",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "423", description = "PLATFORM_LOCKED",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/login")
    ResponseEntity<PlatformSession> platformLogin(@Valid @RequestBody PlatformLoginRequest request) {
        // Not signed in yet, and platform_user is visible only to the platform realm: look it up as system.
        PlatformAuthService.Session s = TenantContext.callAsSystem(() -> auth.login(request.email(), request.password()));
        return session(s);
    }

    @Operation(summary = "Second step of a staff sign-in: the hardware key's answer",
            description = "Send what navigator.credentials.get returned for the challenge from /login.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Signed in with a key")
    @ApiResponse(responseCode = "401", description = "PLATFORM_MFA_FAILED (expired, wrong key, copied key)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/mfa/verify")
    ResponseEntity<PlatformSession> verifyKey(@Valid @RequestBody MfaVerifyRequest r) {
        PlatformAuthService.Session s = TenantContext.callAsSystem(() -> auth.completeMfa(r.challengeId(), r.credentialId(),
                r.clientDataJSON(), r.authenticatorData(), r.signature()));
        return session(s);
    }

    @Operation(summary = "Break-glass sign-in (SEC-06)",
            description = "The sealed emergency account. Needs a reason; gives every right for a short time; every use raises "
                    + "a CRITICAL alert and is reviewed afterwards.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Signed in (short session)")
    @ApiResponse(responseCode = "400", description = "PRIVILEGED_REASON_INVALID or field errors",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "PLATFORM_INVALID_CREDENTIALS",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/break-glass")
    ResponseEntity<PlatformSession> breakGlass(@Valid @RequestBody BreakGlassRequest r, HttpServletRequest http) {
        PlatformAuthService.Session s = TenantContext.callAsSystem(() -> auth.breakGlass(r.email(), r.password(), r.reason(),
                http.getRemoteAddr()));
        return session(s);
    }

    @Operation(summary = "My hardware keys")
    @GetMapping("/mfa/keys")
    KeyList myKeys() {
        return new KeyList(privileged.myKeys().stream().map(PlatformAuthController::keyView).toList());
    }

    @Operation(summary = "Start adding a hardware key", description = "Returns the options for navigator.credentials.create.")
    @ApiResponse(responseCode = "200", description = "The options")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_WEBAUTHN_NOT_CONFIGURED, PRIVILEGED_KEY_LIMIT")
    @PostMapping("/mfa/keys/options")
    KeyOptions keyOptions() {
        PlatformAuthService.Staff me = auth.me(access.requireUserId(), access.currentPermissions());
        WebAuthnService.RegistrationOptions o = webauthn.registrationOptions(me.id(), me.email(), me.fullName());
        return new KeyOptions(o.challengeId(), o.publicKey());
    }

    @Operation(summary = "Finish adding a hardware key", description = "Send what navigator.credentials.create returned.")
    @ApiResponse(responseCode = "201", description = "Registered")
    @ApiResponse(responseCode = "400", description = "PRIVILEGED_KEY_REJECTED or field errors")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_KEY_EXISTS, PRIVILEGED_KEY_LIMIT")
    @PostMapping("/mfa/keys")
    ResponseEntity<KeyView> addKey(@Valid @RequestBody KeyRequest r) {
        Key k = webauthn.register(access.requireUserId(), r.challengeId(), r.label(), r.clientDataJSON(), r.attestationObject());
        return ResponseEntity.status(201).body(keyView(k));
    }

    @Operation(summary = "Remove a hardware key", description = "Your own, or anyone's with platform.privileged.manage.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "404", description = "PRIVILEGED_KEY_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRIVILEGED_LAST_KEY, PRIVILEGED_KEY_REVOKED")
    @DeleteMapping("/mfa/keys/{id}")
    ResponseEntity<Void> removeKey(@PathVariable UUID id) {
        privileged.revokeKey(id);
        return ResponseEntity.noContent().build();
    }

    private static KeyView keyView(Key k) {
        return new KeyView(k.id(), k.userId(), k.staffName(), k.label(), k.createdAt(), k.lastUsedAt());
    }

    private static ResponseEntity<PlatformSession> session(PlatformAuthService.Session s) {
        PlatformStaff staff = s.staff() == null ? null : view(s.staff());
        if (s.mfa() != null) {
            WebAuthnService.SignInChallenge c = s.mfa();
            return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(new PlatformSession(null, "Bearer", 0,
                    null, null, true, false, new MfaChallenge(c.challengeId(), c.challenge(), c.rpId(), c.credentialIds(),
                            c.timeoutSeconds())));
        }
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new PlatformSession(s.token().value(), "Bearer", s.token().expiresInSeconds(), s.token().expiresAt(),
                        staff, false, s.enrolmentRequired(), null));
    }

    @Operation(summary = "The signed-in staff member and their permissions")
    @GetMapping("/me")
    PlatformStaff platformMe() {
        return view(auth.me(access.requireUserId(), access.currentPermissions()));
    }

    private static PlatformStaff view(PlatformAuthService.Staff s) {
        return new PlatformStaff(s.id(), s.email(), s.fullName(), s.permissions());
    }
}
