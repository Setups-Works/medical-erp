package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Offer", description = "weekdays: 1 Monday to 7 Sunday. summary: the offer in words.")
public record OfferResponse(UUID id, String name, String kind, UUID branchId, String branchName, int priority,
        boolean combinable, String benefit, String value, String maxDiscount, String minBill, Integer minQty,
        Integer buyQty, Integer getQty, Integer nearExpiryDays, LocalDate validFrom, LocalDate validTo,
        List<Integer> weekdays, String fromTime, String toTime, UUID segmentId, String segmentName, Integer spendDays,
        String spendMin, String couponCode, Integer maxUses, Integer maxUsesPerCustomer, List<Target> targets,
        boolean active, String state, long uses, String discountGiven, String summary, boolean canEdit, long version) {

    @Schema(name = "OfferTarget", description = "type ITEM, CATEGORY or MANUFACTURER. qty: packs of it in one combo. reward: what a buy-and-get offer gives. price: a pack, in a flash sale.")
    public record Target(String type, UUID id, String name, Integer qty, boolean reward, String price) {
    }
}
