package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.ServiceItemRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.ServiceItemUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.ServiceItemListResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ServiceItemResponse;
import com.setupsworks.marunthagam.modules.sales.service.ServiceItemService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Services billed at the counter (POS-26). The full list needs sales.service.manage, the ones in use sales.bill.create: the
 * service checks which.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/service-items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.service.manage")
@Tag(name = "Counter services", description = "What the counter bills without stock: checks, injections, delivery.")
class ServiceItemController {

    private final ServiceItemService service;

    ServiceItemController(ServiceItemService service) {
        this.service = service;
    }

    @Operation(summary = "The services, by name", description = "active=true needs sales.bill.create; all of them needs sales.service.manage.")
    @ApiResponse(responseCode = "200", description = "The services")
    @RequiresPermission({ "sales.bill.create", "sales.service.manage" })
    @GetMapping
    ServiceItemListResponse listServiceItems(@RequestParam(defaultValue = "true") boolean active) {
        return service.list(active);
    }

    @Operation(summary = "Add a service")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "400", description = "SALES_SERVICE_INVALID")
    @ApiResponse(responseCode = "409", description = "SALES_SERVICE_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ServiceItemResponse createServiceItem(@Valid @RequestBody ServiceItemRequest body) {
        return service.create(body);
    }

    @Operation(summary = "Change a service or switch it off", description = "Bills already made keep what they were billed with.")
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(responseCode = "404", description = "SALES_SERVICE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_SERVICE_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ServiceItemResponse updateServiceItem(@PathVariable UUID id, @Valid @RequestBody ServiceItemUpdateRequest body) {
        return service.update(id, body.service(), body.version());
    }
}
