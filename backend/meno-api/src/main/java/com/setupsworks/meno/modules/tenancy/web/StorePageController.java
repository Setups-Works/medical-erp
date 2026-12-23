package com.setupsworks.meno.modules.tenancy.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.tenancy.service.StorePageService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/** OMN-01: a branch's public page and its settings. The public call is rate-limited per IP. */
@Tag(name = "Store page")
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
class StorePageController {

    private static final String TIME = "([01][0-9]|2[0-3]):[0-5][0-9]";

    @Schema(name = "StoreHoursRequest")
    record HoursRequest(@Min(1) @Max(7) int day, @NotNull @Pattern(regexp = TIME) String opens, @NotNull @Pattern(regexp = TIME) String closes) {
    }

    @Schema(name = "StorePageRequest")
    record PageRequest(
            @NotNull(message = "Enter the page address.") @Size(min = 3, max = 60, message = "Use 3 to 60 characters.")
            @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*", message = "Use small letters, numbers and single hyphens.") String slug,
            boolean published, @Size(max = 500, message = "Use up to 500 characters.") String about,
            @Pattern(regexp = "|\\+91[6-9][0-9]{9}", message = "Enter a 10-digit mobile number.") String whatsapp,
            @NotNull @Size(max = 28) List<@Valid @NotNull HoursRequest> hours) {
    }

    private final StorePageService service;

    StorePageController(StorePageService service) {
        this.service = service;
    }

    @GetMapping("/branches/{id}/store-page")
    StorePageService.Settings getStorePageSettings(@PathVariable UUID id) {
        return service.settings(id);
    }

    /** If-Match: its version; 0 when it was never saved. */
    @PutMapping(path = "/branches/{id}/store-page", consumes = MediaType.APPLICATION_JSON_VALUE)
    StorePageService.Settings saveStorePageSettings(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @Valid @RequestBody PageRequest r) {
        var hours = r.hours().stream().map(h -> new StorePageService.Hours(h.day(), h.opens(), h.closes())).toList();
        return service.save(id, new StorePageService.Settings(r.slug(), r.published(), r.about(), r.whatsapp(), hours, null, 0),
                Versions.fromIfMatch(ifMatch));
    }

    @SecurityRequirements
    @GetMapping("/public/stores/{slug}")
    StorePageService.Page getStorePage(@PathVariable String slug) {
        return service.page(slug);
    }
}
