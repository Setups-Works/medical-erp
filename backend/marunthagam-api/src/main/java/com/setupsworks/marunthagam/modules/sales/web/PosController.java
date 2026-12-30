package com.setupsworks.marunthagam.modules.sales.web;

import com.setupsworks.marunthagam.modules.sales.service.PosBillService.WalkIn;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosLastRates;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosLastBill;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService;
import com.setupsworks.marunthagam.modules.sales.service.RefusedBillRecorder;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.NewBill;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.NewLine;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.NewPayment;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.NewService;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosBill;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosItems;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosOptions;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosQuote;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The billing counter. Permission is checked in the service; tenant from the token only. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/pos", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Counter billing", description = "Find medicines and batches, price a bill and post it.")
class PosController {

    private final PosBillService service;
    private final RefusedBillRecorder refused;

    PosController(PosBillService service, RefusedBillRecorder refused) {
        this.service = service;
        this.refused = refused;
    }

    record PosLineRequest(@NotNull UUID itemId, @NotNull UUID batchId, @Size(max = 14) String qty,
            @Size(max = 10) String looseQty, @Size(max = 6) String discountPct, @Size(max = 200) String fefoReason, UUID convertedFromItemId) {
    }

    record PosPaymentRequest(@NotNull @Size(max = 10) String tender, @NotNull @Size(max = 14) String amount,
            @Size(max = 40) String reference, UUID terminalId) {
    }

    record PosWalkInRequest(@Size(max = 10) String mobile, @Min(0) @Max(130) Integer age, @Size(max = 10) String gender,
            @Size(max = 300) String address, boolean consent) {
    }

    record PosServiceRequest(@NotNull UUID serviceId, @NotNull @Size(max = 14) String qty) {
    }

    record PosBillRequest(UUID branchId, UUID partyId, @Size(max = 200) String customerName, UUID prescriptionId,
            @Size(max = 6) String billDiscountPct, @NotNull @Size(max = 100) List<@Valid PosLineRequest> lines,
            @Size(max = 10) List<@Valid PosPaymentRequest> payments, @Valid PosWalkInRequest walkIn, UUID doctorId,
            @Size(max = 100) List<@Valid PosServiceRequest> services, @Size(max = 200) List<@Size(max = 200) String> safetyConfirmed,
            @Pattern(regexp = "^$|^[A-Za-z0-9-]{3,20}$", message = "Use 3 to 20 letters, digits or hyphens.") String couponCode, UUID pharmacistId) {

        NewBill toBill() {
            return new NewBill(branchId, partyId, customerName, prescriptionId, billDiscountPct,
                    lines.stream().map(l -> new NewLine(l.itemId(), l.batchId(), l.qty(), l.looseQty(),
                            l.discountPct(), l.fefoReason(), l.convertedFromItemId())).toList(),
                    payments == null ? List.of()
                            : payments.stream().map(p -> new NewPayment(p.tender(), p.amount(), p.reference(), p.terminalId()))
                                    .toList(),
                    walkIn == null ? null : new WalkIn(walkIn.mobile(), walkIn.age(), walkIn.gender(), walkIn.address(), walkIn.consent()),
                    doctorId, services == null ? List.of() : services.stream().map(s -> new NewService(s.serviceId(), s.qty())).toList(), safetyConfirmed,
                    couponCode, true, pharmacistId);
        }
    }

    @Operation(summary = "Branches, payment modes and counter settings for the billing screen")
    @ApiResponse(responseCode = "200", description = "The options")
    @GetMapping("/options")
    PosOptions posOptions() {
        return service.options();
    }

    @Operation(summary = "Medicines with their sellable batches, first expiry first",
            description = "By name, brand, generic name, salt, manufacturer, code or barcode. similar=true: nothing matched as typed, these names look alike.")
    @ApiResponse(responseCode = "200", description = "Up to 20 medicines")
    @ApiResponse(responseCode = "400", description = "SALES_POS_SEARCH_TOO_SHORT")
    @GetMapping("/items")
    PosItems posItems(@RequestParam @Size(max = 100) String q, @RequestParam(required = false) UUID branchId) {
        return service.search(branchId, q);
    }

    @Operation(summary = "Medicines with the same salts, strength and form: in stock first, then by early expiry and margin")
    @ApiResponse(responseCode = "200", description = "Up to 20 medicines")
    @ApiResponse(responseCode = "404", description = "SALES_POS_ITEM_NOT_FOUND")
    @GetMapping("/items/{itemId}/substitutes")
    PosItems posSubstitutes(@PathVariable UUID itemId, @RequestParam(required = false) UUID branchId) {
        return service.substitutes(branchId, itemId);
    }

    @Operation(summary = "A customer's last bill with today's stock, to bill it again")
    @ApiResponse(responseCode = "200", description = "The lines; empty when the customer has no bill")
    @ApiResponse(responseCode = "404", description = "SALES_POS_CUSTOMER_NOT_FOUND")
    @GetMapping("/customers/{partyId}/last-bill")
    PosLastBill posLastBill(@PathVariable UUID partyId, @RequestParam(required = false) UUID branchId) {
        return service.lastBill(branchId, partyId);
    }

    @Operation(summary = "What a customer last paid for each medicine")
    @ApiResponse(responseCode = "200", description = "One entry per medicine the customer has bought")
    @GetMapping("/customers/{partyId}/last-rates")
    PosLastRates posLastRates(@PathVariable UUID partyId, @RequestParam List<UUID> itemId) {
        return service.lastRates(partyId, itemId);
    }

    @Operation(summary = "Price a bill without saving it")
    @ApiResponse(responseCode = "200", description = "Lines and totals")
    @ApiResponse(responseCode = "422", description = "SALES_POS_* (batch, stock, discount, tax or MRP rule)")
    @PostMapping(path = "/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    PosQuote posQuote(@Valid @RequestBody PosBillRequest body,
            @io.swagger.v3.oas.annotations.Parameter(description = "The bill's own client id (its Idempotency-Key): a manager's discount approval for that bill lifts the limit in the quote too (POS-21)")
            @org.springframework.web.bind.annotation.RequestParam(required = false) java.util.UUID approvalKey) {
        return service.quote(body.toBill(), approvalKey);
    }

    @Operation(summary = "Post a counter bill: invoice, payments and stock in one transaction")
    @ApiResponse(responseCode = "201", description = "Posted")
    @ApiResponse(responseCode = "200", description = "The same Idempotency-Key again: the earlier bill")
    @ApiResponse(responseCode = "422", description = "SALES_POS_* or a prescription / credit rule")
    @PostMapping(path = "/bills", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PosBill> posPost(@Valid @RequestBody PosBillRequest body,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey) {
        PosBill bill;
        try {
            bill = service.post(body.toBill(), idempotencyKey);
        } catch (MarunthagamException e) {
            // The billing transaction has rolled back; keep a note for the exception report (RPT-18).
            if ("INVENTORY_INSUFFICIENT_STOCK".equals(e.code())) {
                refused.record(body.branchId(), e.code(), e.getMessage());
            }
            throw e;
        }
        return ResponseEntity.status(bill.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(bill);
    }
}
