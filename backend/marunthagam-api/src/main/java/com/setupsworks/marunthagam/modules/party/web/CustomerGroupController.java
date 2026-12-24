package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.CustomerGroupService;
import com.setupsworks.marunthagam.modules.party.service.CustomerGroupService.CustomerGroup;
import com.setupsworks.marunthagam.modules.party.service.CustomerGroupService.CustomerGroups;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RestController;

/** Customer groups (PTY-12). Permissions are checked in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/customer-groups", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer groups", description = "Groups of customers with default discount and credit terms.")
class CustomerGroupController {

    record CustomerGroupRequest(@NotBlank(message = "Enter a name.") @Size(max = 100) String name,
            @Size(max = 10) String discountPct, @Size(max = 6) String maxDiscountPct,
            @Size(max = 20) String creditLimit, Integer creditDays,
            @NotNull Boolean active, @Size(max = 20) String groupType, UUID priceListId) {

        CustomerGroupService.GroupInput input() {
            return new CustomerGroupService.GroupInput(name, discountPct, maxDiscountPct, creditLimit, creditDays,
                    active, groupType, priceListId);
        }
    }

    private final CustomerGroupService service;

    CustomerGroupController(CustomerGroupService service) {
        this.service = service;
    }

    @Operation(summary = "All customer groups")
    @ApiResponse(responseCode = "200", description = "Active first, then by name")
    @GetMapping
    CustomerGroups listCustomerGroups() {
        return service.list();
    }

    @Operation(summary = "Group types and price lists to choose from")
    @GetMapping("/options")
    CustomerGroupService.GroupOptions customerGroupOptions() {
        return service.options();
    }

    @Operation(summary = "Add a customer group")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "409", description = "PARTY_GROUP_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerGroup> createCustomerGroup(@Valid @RequestBody CustomerGroupRequest r) {
        CustomerGroup g = service.create(r.input());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(g.version())).body(g);
    }

    @Operation(summary = "Change a customer group", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "404", description = "PARTY_GROUP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_GROUP_NAME_TAKEN")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerGroup> updateCustomerGroup(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerGroupRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        CustomerGroup g = service.update(id, r.input(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(g.version())).body(g);
    }
}
