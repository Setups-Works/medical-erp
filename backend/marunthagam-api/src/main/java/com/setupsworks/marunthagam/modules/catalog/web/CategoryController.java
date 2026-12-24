package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.CategoryService;
import com.setupsworks.marunthagam.modules.catalog.service.CategoryService.Category;
import com.setupsworks.marunthagam.modules.catalog.service.CategoryService.CategoryChange;
import com.setupsworks.marunthagam.modules.catalog.service.CategoryService.NewCategory;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

/** Medicine categories and therapeutic classes (/masters/categories, CAT-06). Permission checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/item-categories", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Medicine categories", description = "Categories and therapeutic classes: two levels each.")
class CategoryController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";

    private final CategoryService service;

    CategoryController(CategoryService service) {
        this.service = service;
    }

    @Operation(summary = "All categories and therapeutic classes",
            description = "Top-level groups first, each followed by its sub-groups. kind = CATEGORY or "
                    + "THERAPEUTIC_CLASS; active = true / false filters by status. Not paged: a pharmacy's tree is small.")
    @ApiResponse(responseCode = "200", description = "The groups")
    @ApiResponse(responseCode = "400", description = "CATALOG_CATEGORY_KIND_UNKNOWN")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    List<Category> listCategories(@RequestParam(required = false) @Size(max = 30) String kind,
            @RequestParam(required = false) Boolean active) {
        return service.list(kind, active);
    }

    @Operation(summary = "Add a category, therapeutic class or sub-group",
            description = "parentId makes it a sub-group of an active top-level group of the same kind. "
                    + "A maximum discount can be set on medicine categories only.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "CATALOG_CATEGORY_KIND_UNKNOWN, CATALOG_CATEGORY_PARENT_INVALID, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_CATEGORY_NOT_FOUND (parent)")
    @ApiResponse(responseCode = "409", description = "CATALOG_CATEGORY_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Category> createCategory(@Valid @RequestBody NewCategoryRequest r) {
        Category c = service.create(new NewCategory(r.kind(), r.parentId(), r.name().trim(), r.maxDiscountPct()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Change a group or its discount cap", description = "If-Match: its version. "
            + "Saving without changes keeps the version. Never deleted.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_CATEGORY_NOT_FOUND (also another tenant's group)")
    @ApiResponse(responseCode = "409", description = "CATALOG_CATEGORY_NAME_TAKEN, "
            + "CATALOG_CATEGORY_HAS_ACTIVE_CHILDREN, CATALOG_CATEGORY_PARENT_INACTIVE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Category> updateCategory(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CategoryUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        Category c = service.update(id, new CategoryChange(r.name().trim(), r.active(), r.maxDiscountPct(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    /** Limits follow item_category (V202612011400): name 1–100, no control characters. */
    record NewCategoryRequest(
            @NotBlank @Pattern(regexp = "CATEGORY|THERAPEUTIC_CLASS", message = "Choose category or therapeutic class.")
            String kind,
            UUID parentId,
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String name,
            @Size(max = 6) String maxDiscountPct) {
    }

    record CategoryUpdateRequest(
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String name,
            @NotNull Boolean active, @Size(max = 6) String maxDiscountPct) {
    }
}
