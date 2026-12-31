package com.setupsworks.marunthagam.modules.tenancy.web;

import com.setupsworks.marunthagam.modules.tenancy.service.MyLanguageService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own screen language (PLT-18). Needs a sign-in only. */
@RestController
@RequestMapping(path = "/api/v1/me/language", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "My language")
class MyLanguageController {

    record MyLanguageRequest(@Size(max = 50) String language) {
    }

    private final MyLanguageService service;

    MyLanguageController(MyLanguageService service) {
        this.service = service;
    }

    @Operation(operationId = "getMyLanguage", summary = "The language I see Marunthagam in, and the choices")
    @GetMapping
    MyLanguageService.MyLanguage get() {
        return service.get();
    }

    @Operation(operationId = "setMyLanguage", summary = "Choose my language", description = "No language goes back to the business's own. 400 TENANCY_OPTION_INVALID for one not in the list.")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    MyLanguageService.MyLanguage set(@Valid @RequestBody MyLanguageRequest r) {
        return service.set(r.language());
    }
}
