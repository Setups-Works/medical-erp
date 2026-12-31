package com.setupsworks.marunthagam.modules.identity.web;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.identity.service.RoleDiscountLimitService;
import com.setupsworks.marunthagam.modules.identity.service.RoleDiscountLimitService.RoleDiscountLimit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Discount limit per role (Settings home, PLT-13). Reading needs {@code identity.role.view}, saving
 * {@code identity.role.manage} (checked in the service). Another tenant's role code answers 404.
 */
@RestController
@RequestMapping(path = "/api/v1/admin/roles", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Role discount limits", description = "The most discount each role may give. A role without a limit "
        + "has no role-level cap.")
class RoleDiscountLimitController {

    private final RoleDiscountLimitService service;

    RoleDiscountLimitController(RoleDiscountLimitService service) {
        this.service = service;
    }

    @Operation(summary = "Discount limit of every active role",
            description = "maxDiscountPct is decimal text such as \"10.00\", or null for no limit. version is the "
                    + "If-Match value for the PUT (0 while the role has never had a limit saved).")
    @ApiResponse(responseCode = "200", description = "Marunthagam's default roles and your own, in display order")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/discount-limits")
    List<RoleDiscountLimit> listLimits() {
        return service.list();
    }

    @Operation(summary = "Set or clear a role's discount limit", description = "maxDiscountPct 0 to 100 with at most "
            + "2 decimals; null clears the limit. If-Match: the version from the list. Saving the current value "
            + "changes nothing.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, IDENTITY_DISCOUNT_LIMIT_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "IDENTITY_ROLE_NOT_FOUND (also another tenant's role)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{code}/discount-limit", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RoleDiscountLimit> setLimit(@PathVariable String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DiscountLimitRequest r) {
        RoleDiscountLimit saved = service.change(code, r.maxDiscountPct(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    /** Null clears the limit. Bounds follow ck_role_discount_limit_pct and numeric(5,2). */
    record DiscountLimitRequest(
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal maxDiscountPct) {
    }
}
