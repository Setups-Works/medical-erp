package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.dto.request.CustomerGroupRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupListResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupOptionsResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupResponse;
import com.setupsworks.marunthagam.modules.party.service.CustomerGroupService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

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
import org.springframework.web.bind.annotation.RestController;

/** Customer groups (PTY-12). Permissions checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/customer-groups", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer groups", description = "Groups of customers with default discount and credit terms.")
class CustomerGroupController {

    private static final String VIEW = "party.group.view";
    private static final String MANAGE = "party.group.manage";

    private final CustomerGroupService service;

    CustomerGroupController(CustomerGroupService service) {
        this.service = service;
    }

    @Operation(summary = "All customer groups")
    @ApiResponse(responseCode = "200", description = "Active first, then by name")
    @GetMapping
    @RequiresPermission(VIEW)
    CustomerGroupListResponse listCustomerGroups() {
        return service.list();
    }

    @Operation(summary = "Group types and price lists to choose from")
    @GetMapping("/options")
    @RequiresPermission(VIEW)
    CustomerGroupOptionsResponse customerGroupOptions() {
        return service.options();
    }

    @Operation(summary = "Add a customer group")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "409", description = "PARTY_GROUP_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CustomerGroupResponse> createCustomerGroup(@Valid @RequestBody CustomerGroupRequest r) {
        CustomerGroupResponse g = service.create(r);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(g.version())).body(g);
    }

    @Operation(summary = "Change a customer group", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "404", description = "PARTY_GROUP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_GROUP_NAME_TAKEN")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CustomerGroupResponse> updateCustomerGroup(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerGroupRequest r) {
        CustomerGroupResponse g = service.update(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(g.version())).body(g);
    }
}
