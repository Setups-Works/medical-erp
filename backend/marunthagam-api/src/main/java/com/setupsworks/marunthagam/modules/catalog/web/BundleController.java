package com.setupsworks.marunthagam.modules.catalog.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateBundleRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateBundleRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundleOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundlePageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundleResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemBundlesResponse;
import com.setupsworks.marunthagam.modules.catalog.service.BundleService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bundles / kits (/masters/items/bundles, CAT-26). Permissions checked here; tenant from the token only.
 * The master only: billing does not read bundles and nothing takes stock from the components yet.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/item-bundles", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.bundle.view")
@Tag(name = "Bundles", description = "Kits sold as one line and made of component medicines (master only).")
class BundleController {

    private final BundleService service;

    BundleController(BundleService service) {
        this.service = service;
    }

    @Operation(summary = "Limits for the bundle form", description = "The fewest and most medicines a bundle may be "
            + "made of (configuration) and the text limits. Needs catalog.bundle.view.")
    @ApiResponse(responseCode = "200", description = "The limits")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    BundleOptionsResponse getBundleOptions() {
        return service.options();
    }

    @Operation(summary = "Bundles by name (page envelope)", description = "q finds names, codes, barcodes and component "
            + "medicine names containing it (names starting with it first); active = true / false filters. counts "
            + "holds the active and inactive bundles for the search (whatever the active filter) for the tabs. Each "
            + "bundle carries its components. Selling a bundle and taking stock from its components is NOT built.")
    @ApiResponse(responseCode = "200", description = "One page of bundles")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BundlePageResponse listBundles(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "One bundle", description = "ETag = version. Another business's id is 404.")
    @ApiResponse(responseCode = "200", description = "The bundle")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_BUNDLE_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<BundleResponse> getBundle(@PathVariable UUID id) {
        BundleResponse b = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(b.version())).body(b);
    }

    @Operation(summary = "Active bundles that use a medicine", description = "For the warning before a medicine is "
            + "deactivated or discontinued: it is NOT blocked, the bundle would just no longer be usable. Another "
            + "business's medicine is 404 CATALOG_ITEM_NOT_FOUND.")
    @ApiResponse(responseCode = "200", description = "The bundles, by name")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND")
    @GetMapping("/by-item/{itemId}")
    ItemBundlesResponse getBundlesUsingItem(@PathVariable UUID itemId) {
        return service.usingItem(itemId);
    }

    @Operation(summary = "Add a bundle", description = "A name, an optional code and barcode, and 2 or more "
            + "different active medicines with a quantity each (limits: GET /options). The code and barcode must not "
            + "belong to another bundle or to a medicine. No price is stored. Send an Idempotency-Key (UUID): "
            + "repeating the request with the same key returns the same bundle (200, Idempotent-Replayed: true).")
    @ApiResponse(responseCode = "201", description = "Added; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, CATALOG_BUNDLE_QTY_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_BUNDLE_NAME_TAKEN, CATALOG_BUNDLE_CODE_TAKEN, "
            + "CATALOG_BUNDLE_BARCODE_TAKEN")
    @ApiResponse(responseCode = "422", description = "CATALOG_BUNDLE_COMPONENTS_COUNT, "
            + "CATALOG_BUNDLE_COMPONENT_DUPLICATE, CATALOG_BUNDLE_COMPONENT_INVALID, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("catalog.bundle.manage")
    ResponseEntity<BundleResponse> createBundle(@Valid @RequestBody CreateBundleRequest request,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same bundle")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        BundleService.Created created = service.create(request, idempotencyKey);
        BundleResponse b = created.bundle();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok().header("Idempotent-Replayed", "true")
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/item-bundles/" + b.id()))
                .header(HttpHeaders.ETAG, Versions.etag(b.version())).body(b);
    }

    @Operation(summary = "Change a bundle (whole set of values)", description = "If-Match: its version. The components "
            + "are replaced by the list sent. An active bundle's components may be edited (nothing is posted against "
            + "bundles yet). Only components that are new are checked for being active and not discontinued; making "
            + "an inactive bundle active again checks them all. Saving without changes keeps the version. Never "
            + "deleted: make it inactive (active = false) to keep its history.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, CATALOG_BUNDLE_QTY_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_BUNDLE_NOT_FOUND (also another business's bundle)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, CATALOG_BUNDLE_NAME_TAKEN, "
            + "CATALOG_BUNDLE_CODE_TAKEN, CATALOG_BUNDLE_BARCODE_TAKEN")
    @ApiResponse(responseCode = "422", description = "CATALOG_BUNDLE_COMPONENTS_COUNT, "
            + "CATALOG_BUNDLE_COMPONENT_DUPLICATE, CATALOG_BUNDLE_COMPONENT_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("catalog.bundle.manage")
    ResponseEntity<BundleResponse> updateBundle(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateBundleRequest request) {
        BundleResponse b = service.update(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(b.version())).body(b);
    }
}
