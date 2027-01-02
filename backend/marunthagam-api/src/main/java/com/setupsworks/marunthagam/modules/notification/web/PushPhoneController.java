package com.setupsworks.marunthagam.modules.notification.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.service.PushService;
import com.setupsworks.marunthagam.modules.notification.service.PushService.PushPhoneState;
import com.setupsworks.marunthagam.security.JwtTokenService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Pushes on the phone that asks (MF-07). Needs a signed-in person only: the business, the person and the phone's session come from the token. */
@RestController
@RequestMapping(path = "/api/v1/push-phone", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Push phone", description = "Notifications on the signed-in phone while the app is closed.")
class PushPhoneController {

    private final PushService service;

    PushPhoneController(PushService service) {
        this.service = service;
    }

    @Operation(summary = "Does this phone get pushes?")
    @ApiResponse(responseCode = "200", description = "Whether pushes can be sent at all, and whether this phone gets them")
    @GetMapping
    PushPhoneState getPushPhone(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return service.state(session(jwt));
    }

    @Operation(summary = "Send pushes to this phone", description = "Sent again at each start of the app. A phone that was somebody else's is theirs no more. Signing out removes it.")
    @ApiResponse(responseCode = "200", description = "This phone gets pushes")
    @PutMapping
    PushPhoneState savePushPhone(@Valid @RequestBody PushPhoneRequest request, @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return service.register(session(jwt), request.token(), request.platform());
    }

    @Operation(summary = "Send no more pushes to this phone")
    @ApiResponse(responseCode = "204", description = "Removed (also when it was not there)")
    @DeleteMapping
    ResponseEntity<Void> removePushPhone(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        service.remove(session(jwt));
        return ResponseEntity.noContent().build();
    }

    private static UUID session(Jwt jwt) {
        String session = jwt.getClaimAsString(JwtTokenService.CLAIM_SESSION);
        return session == null ? null : UUID.fromString(session);
    }

    record PushPhoneRequest(
            @NotBlank @Pattern(regexp = "Expo(nent)?PushToken\\[[A-Za-z0-9_-]{10,150}\\]", message = "This is not a push address.") String token,
            @NotBlank @Pattern(regexp = "IOS|ANDROID", message = "Choose IOS or ANDROID.") String platform) {
    }
}
