package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryOrderRequest")
public record DeliveryOrderRequest(@NotNull UUID branchId, @Size(max = 40) String billNo,
        @NotBlank(message = "Enter the name.") @Size(max = 200) String customerName,
        @NotNull @Pattern(regexp = "[6-9][0-9]{9}", message = "Enter a 10-digit mobile number.") String phone,
        @NotBlank(message = "Enter the address.") @Size(max = 500) String address,
        @Pattern(regexp = "[0-9]{1,13}(\\.[0-9]{1,2})?", message = "Enter an amount.") String amount, boolean cashOnDelivery,
        @Size(max = 300) String note,
        @Pattern(regexp = "|[1-9][0-9]{5}", message = "Enter a 6-digit PIN code.") String pincode) {
}
