package com.setupsworks.marunthagam.modules.accounting.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.accounting.service.CommissionVoucherService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Commission vouchers")
@RestController
@RequestMapping(path = "/api/v1/accounting/commission-vouchers", produces = MediaType.APPLICATION_JSON_VALUE)
class CommissionVoucherController {

    @Schema(name = "CommissionVoucherRequest")
    record Request(@NotNull UUID id, @NotBlank @Pattern(regexp = "SALESMAN|AGENT") String payeeType,
            UUID salesmanId, @Size(max = 100) String agentName, LocalDate date, @NotNull LocalDate from,
            @NotNull LocalDate to, @DecimalMin("0.01") @DecimalMax("9999999999") @Schema(type = "string") BigDecimal baseAmount,
            @DecimalMin("0.01") @DecimalMax("100") @Schema(type = "string") BigDecimal percent, UUID agentId,
            @Pattern(regexp = "SALES|PURCHASE") String side) {
    }

    @Schema(name = "CommissionCancelRequest")
    record Cancel(@NotBlank @Size(max = 200) String reason) {
    }

    @Schema(name = "CommissionVouchers")
    record Vouchers(List<CommissionVoucherService.View> items, List<CommissionVoucherService.Payee> payees) {
    }

    private final CommissionVoucherService service;

    CommissionVoucherController(CommissionVoucherService service) {
        this.service = service;
    }

    @GetMapping
    Vouchers getCommissionVouchers() {
        return new Vouchers(service.list(), service.payees());
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    CommissionVoucherService.View postCommissionVoucher(@Valid @RequestBody Request r) {
        return service.post(new CommissionVoucherService.Create(r.id(), r.payeeType(), r.salesmanId(), r.agentName(),
                r.date(), r.from(), r.to(), r.baseAmount(), r.percent(), r.agentId(), r.side()));
    }

    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    CommissionVoucherService.View cancelCommissionVoucher(@PathVariable UUID id, @Valid @RequestBody Cancel r) {
        return service.cancel(id, r.reason());
    }
}
