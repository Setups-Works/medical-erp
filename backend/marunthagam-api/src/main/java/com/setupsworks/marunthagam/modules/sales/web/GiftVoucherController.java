package com.setupsworks.marunthagam.modules.sales.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherCheckRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherExtendRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherRefundRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherSaleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherCheckResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherReminderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherResponse;
import com.setupsworks.marunthagam.modules.sales.service.GiftVoucherService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Gift vouchers (/crm/vouchers, CRM-09). A bill is paid with one through /pos/bills, tender VOUCHER with the code as the reference. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/gift-vouchers", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.voucher.view")
@Tag(name = "Gift vouchers", description = "Vouchers sold for money and spent on bills of the same company.")
public class GiftVoucherController {

    private final GiftVoucherService service;

    GiftVoucherController(GiftVoucherService service) {
        this.service = service;
    }

    @Operation(operationId = "listGiftVouchers", summary = "Gift vouchers sold at the branches the person works at, newest first",
            description = "Needs sales.voucher.view. q: the name, the last four letters or the whole code. state ACTIVE, USED, EXPIRED, CANCELLED, CLOSED or ALL.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "SALES_VOUCHER_STATE_INVALID")
    @GetMapping
    GiftVoucherPageResponse list(@RequestParam(required = false) @Size(max = 100) String q, @RequestParam(required = false) String state, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, state, page, size);
    }

    @Operation(operationId = "getGiftVoucherOptions", summary = "Branches, payment modes, the highest value and the usual last day")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping("/options")
    GiftVoucherOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listCustomerGiftVouchers", summary = "A customer's vouchers that can pay a bill at this branch, without their codes",
            description = "Needs sales.bill.create. At most five, the one ending first on top.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "SALES_VOUCHER_BRANCH_INVALID")
    @RequiresPermission("sales.bill.create")
    @GetMapping("/usable")
    List<GiftVoucherReminderResponse> usable(@RequestParam UUID partyId, @RequestParam(required = false) UUID branchId) {
        return service.ofCustomer(partyId, branchId);
    }

    @Operation(operationId = "getGiftVoucher", summary = "One gift voucher with everything that happened on it", description = "The code is only sent to people with sales.voucher.manage.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "SALES_VOUCHER_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<GiftVoucherResponse> get(@PathVariable UUID id) {
        return answer(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "sellGiftVoucher", summary = "Sell a gift voucher", description = "Needs sales.voucher.manage. The money is booked as owed, not as a sale, and carries no GST.")
    @ApiResponse(responseCode = "201", description = "Sold")
    @ApiResponse(responseCode = "400", description = "SALES_VOUCHER_VALUE_INVALID, _TENDER_INVALID, _BRANCH_INVALID, _EXPIRY_INVALID, _TEXT_INVALID")
    @ApiResponse(responseCode = "404", description = "SALES_VOUCHER_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_VOUCHER_ID_USED")
    @RequiresPermission("sales.voucher.manage")
    @PostMapping
    ResponseEntity<GiftVoucherResponse> sell(@Valid @RequestBody GiftVoucherSaleRequest r) {
        return answer(HttpStatus.CREATED, service.sell(r));
    }

    @Operation(operationId = "checkGiftVoucher", summary = "What is left on a voucher and whether it can pay a bill here", description = "Needs sales.bill.create. The code goes in the body so it stays out of logs.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "SALES_VOUCHER_NOT_FOUND")
    @RequiresPermission("sales.bill.create")
    @PostMapping("/check")
    GiftVoucherCheckResponse check(@Valid @RequestBody GiftVoucherCheckRequest r) {
        return service.check(r);
    }

    @Operation(operationId = "refundGiftVoucher", summary = "Give the money back for a voucher nobody has used")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "409", description = "SALES_VOUCHER_NOT_REFUNDABLE, COMMON_VERSION_CONFLICT")
    @RequiresPermission("sales.voucher.manage")
    @PostMapping("/{id}/refund")
    ResponseEntity<GiftVoucherResponse> refund(@PathVariable UUID id, @Valid @RequestBody GiftVoucherRefundRequest r, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return answer(HttpStatus.OK, service.refund(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "extendGiftVoucher", summary = "Give a voucher a later last day")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "SALES_VOUCHER_EXPIRY_INVALID")
    @ApiResponse(responseCode = "409", description = "SALES_VOUCHER_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @RequiresPermission("sales.voucher.manage")
    @PutMapping("/{id}/expiry")
    ResponseEntity<GiftVoucherResponse> extend(@PathVariable UUID id, @Valid @RequestBody GiftVoucherExtendRequest r, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return answer(HttpStatus.OK, service.extend(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "closeGiftVoucher", summary = "Take what is left on an expired voucher as income")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "409", description = "SALES_VOUCHER_NOT_EXPIRED, COMMON_VERSION_CONFLICT")
    @RequiresPermission("sales.voucher.manage")
    @PostMapping("/{id}/close")
    ResponseEntity<GiftVoucherResponse> close(@PathVariable UUID id, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return answer(HttpStatus.OK, service.close(id, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<GiftVoucherResponse> answer(HttpStatus status, GiftVoucherResponse v) {
        return ResponseEntity.status(status).eTag("\"" + v.version() + "\"").body(v);
    }
}
