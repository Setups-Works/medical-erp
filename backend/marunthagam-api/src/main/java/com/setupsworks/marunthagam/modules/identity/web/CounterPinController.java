package com.setupsworks.marunthagam.modules.identity.web;

import com.setupsworks.marunthagam.modules.identity.service.CounterPinService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own counter PIN (PLT-10). Needs a sign-in only; nobody can touch another person's. */
@RestController
@RequestMapping(path = "/api/v1/me/counter-pin", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "My counter PIN", description = "The PIN used to switch user at a counter computer.")
class CounterPinController {

    /** The length rule is configuration and is checked by the service; the bound here only keeps the body small. */
    record SetCounterPinRequest(@NotBlank(message = "Enter your password.") @Size(max = 128) String password,
            @NotBlank(message = "Enter a PIN.") @Size(max = 32) @Pattern(regexp = "[0-9]*", message = "Use digits only.") String pin) {
    }

    record RemoveCounterPinRequest(@NotBlank(message = "Enter your password.") @Size(max = 128) String password) {
    }

    private final CounterPinService service;

    CounterPinController(CounterPinService service) {
        this.service = service;
    }

    @Operation(summary = "My counter PIN", description = "Whether I have one, whether I may (not with a passkey), and the PIN rules.")
    @ApiResponse(responseCode = "200", description = "Status and rules")
    @GetMapping
    CounterPinService.Status status() {
        return service.status();
    }

    @Operation(summary = "Set or change my counter PIN", description = "Proves the password again. Replaces any earlier PIN and clears its lock.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "IDENTITY_PASSWORD_WRONG, IDENTITY_PIN_INVALID or COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "409", description = "IDENTITY_PIN_NOT_ALLOWED (the account uses a passkey)")
    @ApiResponse(responseCode = "423", description = "IDENTITY_ACCOUNT_LOCKED after too many wrong passwords")
    @PutMapping
    CounterPinService.Status set(@Valid @RequestBody SetCounterPinRequest request) {
        return service.set(request.password(), request.pin());
    }

    @Operation(summary = "Remove my counter PIN")
    @ApiResponse(responseCode = "200", description = "Removed (also when there was none)")
    @ApiResponse(responseCode = "400", description = "IDENTITY_PASSWORD_WRONG")
    @ApiResponse(responseCode = "423", description = "IDENTITY_ACCOUNT_LOCKED")
    @PostMapping("/remove")
    CounterPinService.Status remove(@Valid @RequestBody RemoveCounterPinRequest request) {
        return service.remove(request.password());
    }
}
