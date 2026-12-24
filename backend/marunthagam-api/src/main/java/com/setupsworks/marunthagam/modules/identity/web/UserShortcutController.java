package com.setupsworks.marunthagam.modules.identity.web;

import com.setupsworks.marunthagam.modules.identity.service.UserShortcutService;
import com.setupsworks.marunthagam.modules.identity.service.UserShortcutService.UserShortcut;
import com.setupsworks.marunthagam.modules.identity.service.UserShortcutService.UserShortcuts;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own shortcut keys (MKT-08). Needs a sign-in only; each person sees and changes their own. */
@RestController
@RequestMapping(path = "/api/v1/me/shortcuts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "My shortcuts", description = "Keys the signed-in person changed from the defaults.")
class UserShortcutController {

    record ShortcutKeysRequest(@NotBlank(message = "Press the keys you want.") @Size(max = 30) String keys) {
    }

    private final UserShortcutService service;

    UserShortcutController(UserShortcutService service) {
        this.service = service;
    }

    @Operation(summary = "The keys I changed")
    @ApiResponse(responseCode = "200", description = "Only changed shortcuts; the rest are the defaults")
    @GetMapping
    UserShortcuts listMyShortcuts() {
        return service.list();
    }

    @Operation(summary = "Change the keys of one shortcut")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "IDENTITY_SHORTCUT_KEYS_INVALID, IDENTITY_SHORTCUT_ID_INVALID")
    @ApiResponse(responseCode = "409", description = "IDENTITY_SHORTCUT_KEYS_TAKEN")
    @PutMapping(path = "/{shortcutId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    UserShortcut setMyShortcut(@PathVariable String shortcutId, @Valid @RequestBody ShortcutKeysRequest r) {
        return service.set(shortcutId, r.keys());
    }

    @Operation(summary = "Put one shortcut back to its default")
    @ApiResponse(responseCode = "204", description = "Done, also when it was never changed")
    @DeleteMapping("/{shortcutId}")
    ResponseEntity<Void> resetMyShortcut(@PathVariable String shortcutId) {
        service.reset(shortcutId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Put every shortcut back to its default")
    @ApiResponse(responseCode = "204", description = "Done")
    @DeleteMapping
    ResponseEntity<Void> resetMyShortcuts() {
        service.resetAll();
        return ResponseEntity.noContent().build();
    }
}
