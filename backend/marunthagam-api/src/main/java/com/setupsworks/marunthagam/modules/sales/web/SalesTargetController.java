package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetScopeFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetLeaderboardResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetResponse;
import com.setupsworks.marunthagam.modules.sales.service.SalesTargetService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sales targets and incentives (WHS-22). The permission is checked here; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/sales-targets", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.target.view")
@Tag(name = "Sales targets", description = "Targets by salesman, area, company or medicine, achievement, incentive slabs and the leaderboard.")
class SalesTargetController {

    private static final String RULES = " Achieved = posted wholesale invoices less posted returns in the target's period, before GST (or packs, without free goods). "
            + "A salesman's sales are those of the customers set to them now; an area is the city of the customer's first address.";

    private final SalesTargetService service;

    SalesTargetController(SalesTargetService service) {
        this.service = service;
    }

    @Operation(operationId = "listSalesTargets", summary = "Targets whose period touches the dates, with what is achieved (page envelope)",
            description = "Needs sales.target.view. from / to default to this month; q searches the salesman, area, company or medicine (2+ letters)." + RULES)
    @ApiResponse(responseCode = "200", description = "One page of targets")
    @ApiResponse(responseCode = "400", description = "SALES_TARGET_RANGE_INVALID, SALES_TARGET_SEARCH_TOO_SHORT")
    @GetMapping
    SalesTargetPageResponse list(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) SalesTargetScopeFilter scope, @RequestParam(required = false) UUID salesmanId,
            @RequestParam(required = false) @Size(max = 100) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(from, to, scope, salesmanId, q, page, size);
    }

    @Operation(operationId = "getSalesTargetLeaderboard", summary = "Salesmen ranked by the average achievement of their targets",
            description = "Needs sales.target.view. Targets whose period touches the dates; each counts over its own whole period.")
    @ApiResponse(responseCode = "200", description = "Best first")
    @ApiResponse(responseCode = "400", description = "SALES_TARGET_RANGE_INVALID")
    @GetMapping("/leaderboard")
    SalesTargetLeaderboardResponse leaderboard(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return service.leaderboard(from, to);
    }

    @Operation(operationId = "getSalesTargetOptions", summary = "Active salesmen, branches and customer areas to choose from", description = "Needs sales.target.view.")
    @GetMapping("/options")
    SalesTargetOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "getSalesTarget", summary = "One target")
    @ApiResponse(responseCode = "200", description = "The target; ETag = the version")
    @ApiResponse(responseCode = "404", description = "SALES_TARGET_NOT_FOUND (also another tenant's)")
    @GetMapping("/{id}")
    ResponseEntity<SalesTargetResponse> get(@PathVariable UUID id) {
        return tagged(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createSalesTarget", summary = "Set a target",
            description = "Needs sales.target.manage. An incentive needs a salesman: PERCENT_ALL pays the highest slab's percent on all the sales, PERCENT_BAND each percent "
                    + "only on the sales inside its slab, FIXED the highest slab's amount." + RULES)
    @ApiResponse(responseCode = "201", description = "Saved; ETag = the version")
    @ApiResponse(responseCode = "400", description = "SALES_TARGET_*_INVALID, field errors")
    @ApiResponse(responseCode = "409", description = "SALES_TARGET_DUPLICATE")
    @RequiresPermission("sales.target.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesTargetResponse> create(@Valid @RequestBody SalesTargetCreateRequest r) {
        return tagged(HttpStatus.CREATED, service.create(r));
    }

    @Operation(operationId = "updateSalesTarget", summary = "Change a target's number, dates, incentive or notes",
            description = "Needs sales.target.manage. If-Match = its version. What the target is about can't change.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the version")
    @ApiResponse(responseCode = "400", description = "SALES_TARGET_*_INVALID, field errors")
    @ApiResponse(responseCode = "404", description = "SALES_TARGET_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_TARGET_DUPLICATE")
    @RequiresPermission("sales.target.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesTargetResponse> update(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SalesTargetUpdateRequest r) {
        return tagged(HttpStatus.OK, service.update(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "deleteSalesTarget", summary = "Remove a target", description = "Needs sales.target.manage. If-Match = its version. The sales are not touched.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "404", description = "SALES_TARGET_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @RequiresPermission("sales.target.manage")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.delete(id, Versions.fromIfMatch(ifMatch));
    }

    private static ResponseEntity<SalesTargetResponse> tagged(HttpStatus status, SalesTargetResponse v) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }
}
