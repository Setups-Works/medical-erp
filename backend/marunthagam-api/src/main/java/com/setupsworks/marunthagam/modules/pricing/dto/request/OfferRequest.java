package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code id}: chosen by the screen, so a repeat after a lost answer is the same offer. */
@Schema(name = "OfferRequest", description = "kind BILL, ITEM, BUY_GET, COMBO or FLASH; benefit PERCENT or AMOUNT (per pack for ITEM, per set for COMBO). weekdays: 1 Monday to 7 Sunday, none sent = every day. "
        + "A FLASH sale runs without a break from validFrom fromTime to validTo toTime and has a price a pack for each medicine; it is worked out before other offers. Fields that don't belong to the kind are ignored.")
public record OfferRequest(UUID id, @NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 10) String kind, UUID branchId, @NotNull @Min(1) @Max(999) Integer priority, boolean combinable,
        @Size(max = 10) String benefit, @Pattern(regexp = MONEY, message = MONEY_TEXT) String value, @Pattern(regexp = MONEY, message = MONEY_TEXT) String maxDiscount,
        @Pattern(regexp = MONEY, message = MONEY_TEXT) String minBill, @Min(1) @Max(9999) Integer minQty, @Min(1) @Max(999) Integer buyQty, @Min(1) @Max(999) Integer getQty,
        @Min(1) @Max(730) Integer nearExpiryDays, LocalDate validFrom, LocalDate validTo, @Size(max = 7) List<@Min(1) @Max(7) Integer> weekdays,
        @Pattern(regexp = "^$|^([01]\\d|2[0-3]):[0-5]\\d$", message = "Enter a time like 14:30.") String fromTime,
        @Pattern(regexp = "^$|^([01]\\d|2[0-3]):[0-5]\\d$", message = "Enter a time like 14:30.") String toTime, UUID segmentId, @Min(1) @Max(3650) Integer spendDays,
        @Pattern(regexp = MONEY, message = MONEY_TEXT) String spendMin, @Pattern(regexp = "^$|^[A-Za-z0-9-]{3,20}$", message = "Use 3 to 20 letters, digits or hyphens.") String couponCode,
        @Min(1) @Max(1_000_000) Integer maxUses, @Min(1) @Max(1000) Integer maxUsesPerCustomer, @Size(max = 200) List<@Valid Target> targets, boolean active) {

    private static final String MONEY = "^$|^\\d{1,9}(\\.\\d{1,2})?$";
    private static final String MONEY_TEXT = "Enter a number above 0, with up to 2 decimals.";

    @Schema(name = "OfferTargetRequest")
    public record Target(@NotNull @Pattern(regexp = "ITEM|CATEGORY|MANUFACTURER") String type, @NotNull UUID id,
            @Min(1) @Max(999) Integer qty, Boolean reward,
            @Pattern(regexp = MONEY, message = MONEY_TEXT) String price) {
    }
}
