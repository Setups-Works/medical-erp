package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.request.CancelCommissionRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.CommissionVoucherRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CommissionListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CommissionVoucherResponse;
import com.setupsworks.marunthagam.modules.accounting.service.CommissionVoucherService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Commission vouchers of salesmen and agents (RPT-21). */
@Tag(name = "Commission vouchers")
@RestController
@RequiresPermission("reporting.commission.view")
@RequestMapping(path = "/api/v1/accounting/commission-vouchers", produces = MediaType.APPLICATION_JSON_VALUE)
class CommissionVoucherController {

    private final CommissionVoucherService service;

    CommissionVoucherController(CommissionVoucherService service) {
        this.service = service;
    }

    @GetMapping
    CommissionListResponse getCommissionVouchers() {
        return service.list();
    }

    @RequiresPermission("accounting.commission.post")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    CommissionVoucherResponse postCommissionVoucher(@Valid @RequestBody CommissionVoucherRequest r) {
        return service.post(r);
    }

    @RequiresPermission("accounting.commission.post")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    CommissionVoucherResponse cancelCommissionVoucher(@PathVariable UUID id, @Valid @RequestBody CancelCommissionRequest r) {
        return service.cancel(id, r.reason());
    }
}
