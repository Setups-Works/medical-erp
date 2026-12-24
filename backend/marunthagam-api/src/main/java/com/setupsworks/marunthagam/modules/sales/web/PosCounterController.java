package com.setupsworks.marunthagam.modules.sales.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.UnknownBarcode;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.ConvertLine;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService.PosConversions;
import com.setupsworks.marunthagam.modules.sales.service.PosCounterService;
import com.setupsworks.marunthagam.modules.sales.service.PosCounterService.PosDoctors;
import com.setupsworks.marunthagam.modules.sales.service.PosCounterService.PosRepeatWalkIns;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lookups around a counter bill. Nothing here changes a bill or stock. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/pos", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Counter billing")
class PosCounterController {

    private final PosCounterService service;
    private final PosBillService bills;

    PosCounterController(PosCounterService service, PosBillService bills) {
        this.service = service;
        this.bills = bills;
    }

    record PosConvertLine(@NotNull UUID itemId, @NotNull UUID batchId, @Size(max = 14) String qty, @Size(max = 10) String looseQty) {
    }

    record PosConvertRequest(UUID branchId, @NotEmpty @Size(max = 100) List<@Valid PosConvertLine> lines) {
    }

    record PosSafetyRequest(UUID partyId, @NotEmpty @Size(max = 100) List<@NotNull UUID> itemIds) {
    }

    @Operation(summary = "Doctors for the bill (POS-05)", description = "Active doctors by name, registration number, clinic or phone; up to 10.")
    @ApiResponse(responseCode = "200", description = "The doctors")
    @GetMapping("/doctors")
    PosDoctors posDoctors(@RequestParam(required = false) @Size(max = 100) String q) {
        return service.doctors(q);
    }

    @Operation(summary = "Lower-price medicines with the same salts for the lines of a bill (POS-23)",
            description = "Needs sales.bill.convert. The cheapest in stock per line, never above MRP. Medicines that need a prescription are left out "
                    + "unless the business allows it. Changes nothing: send convertedFromItemId on the line to bill the switch.")
    @ApiResponse(responseCode = "200", description = "One entry per line that can switch")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping(path = "/conversions", consumes = MediaType.APPLICATION_JSON_VALUE)
    PosConversions posConversions(@Valid @RequestBody PosConvertRequest body) {
        return bills.conversions(body.branchId(), body.lines().stream()
                .map(l -> new ConvertLine(l.itemId(), l.batchId(), l.qty(), l.looseQty())).toList());
    }

    @Operation(summary = "Patient safety warnings for the medicines on a bill (CMP-13)",
            description = "Allergies on the customer's record, the same salt twice, and interactions when the drug reference is on. "
                    + "Each key must be sent back in safetyConfirmed to bill.")
    @ApiResponse(responseCode = "200", description = "The warnings; empty when switched off")
    @ApiResponse(responseCode = "404", description = "SALES_POS_CUSTOMER_NOT_FOUND")
    @PostMapping(path = "/safety", consumes = MediaType.APPLICATION_JSON_VALUE)
    DispensingFacts.Safety posSafety(@Valid @RequestBody PosSafetyRequest body) {
        return service.safety(body.partyId(), body.itemIds());
    }

    @Operation(summary = "What is known about a barcode the counter can't find (CAT-22)")
    @ApiResponse(responseCode = "200", description = "A switched-off medicine of the business, else matches from the medicine reference")
    @GetMapping("/unknown-barcode")
    UnknownBarcode.Found posUnknownBarcode(@RequestParam @Pattern(regexp = "[0-9A-Za-z.\\-]{6,50}") String code) {
        return service.unknownBarcode(code);
    }

    @Operation(summary = "Walk-in mobiles with two or more bills, to save as customers (POS-30)")
    @ApiResponse(responseCode = "200", description = "Up to 50, most visits first")
    @GetMapping("/repeat-walk-ins")
    PosRepeatWalkIns posRepeatWalkIns() {
        return service.repeatWalkIns();
    }
}
