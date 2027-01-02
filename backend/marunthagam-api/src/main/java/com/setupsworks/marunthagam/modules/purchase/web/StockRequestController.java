package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.StockRequestCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.StockRequestCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestCheckResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestCreatedResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestOptionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestResponse;
import com.setupsworks.marunthagam.modules.purchase.service.StockRequestService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Notify when available (CRM-11). Permissions are checked here; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/stock-requests", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock requests", description = "Customers waiting for out-of-stock medicines; they are told when stock arrives and the medicine goes to the short book.")
@RequiresPermission("crm.stockrequest.view")
class StockRequestController {

    private final StockRequestService service;

    StockRequestController(StockRequestService service) {
        this.service = service;
    }

    @Operation(operationId = "getStockRequestOptions", summary = "The branches the viewer works at", description = "Needs crm.stockrequest.view.")
    @GetMapping("/options")
    StockRequestOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listStockRequests", summary = "Customers' stock requests, waiting and notified first", description = "Needs crm.stockrequest.view. Only your own branches.")
    @GetMapping
    StockRequestPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(status, branchId, q, page, size);
    }

    @Operation(operationId = "createStockRequest", summary = "Record a customer's request for an out-of-stock medicine",
            description = "Needs crm.stockrequest.manage. The id is made by the client: a retry returns the first answer (200, replayed). Adds the medicine to the branch's short book. 409 STOCK_REQUEST_IN_STOCK while it is in stock, STOCK_REQUEST_DUPLICATE for the same customer, medicine and branch.")
    @RequiresPermission("crm.stockrequest.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StockRequestCreatedResponse> create(@RequestBody StockRequestCreateRequest body) {
        StockRequestCreatedResponse c = service.create(body);
        return ResponseEntity.status(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(c);
    }

    @Operation(operationId = "checkStockRequests", summary = "Look for arrived stock now and tell the waiting customers", description = "Needs crm.stockrequest.manage. The same check the 15-minute job runs.")
    @RequiresPermission("crm.stockrequest.manage")
    @PostMapping("/check")
    StockRequestCheckResponse check() {
        return service.checkTenant();
    }

    @Operation(operationId = "fulfilStockRequest", summary = "Mark a request as collected", description = "Needs crm.stockrequest.manage. If-Match = the request's version.")
    @RequiresPermission("crm.stockrequest.manage")
    @PostMapping("/{id}/fulfil")
    StockRequestResponse fulfil(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return service.fulfil(id, Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "cancelStockRequest", summary = "Cancel a request with a reason", description = "Needs crm.stockrequest.manage. If-Match = the request's version.")
    @RequiresPermission("crm.stockrequest.manage")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    StockRequestResponse cancel(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody StockRequestCancelRequest r) {
        return service.cancel(id, r, Versions.fromIfMatch(ifMatch));
    }
}
