package com.setupsworks.marunthagam.modules.identity.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.identity.service.SandboxService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Sandbox")
@RestController
@RequestMapping(path = "/api/v1/sandbox", produces = MediaType.APPLICATION_JSON_VALUE)
class SandboxController {

    @Schema(name = "SandboxRequest")
    record Request(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "[6-9][0-9]{9}") String mobile,
            @NotBlank @Size(max = 128) String password, @NotBlank String acceptedTermsVersion) {
    }

    private final SandboxService service;

    SandboxController(SandboxService service) {
        this.service = service;
    }

    @GetMapping
    SandboxService.Status getSandbox() {
        return service.status();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    SandboxService.Status createSandbox(@Valid @RequestBody Request r) {
        return service.create(new SandboxService.Create(r.email(), r.mobile(), r.password(), r.acceptedTermsVersion()));
    }
}
