package com.setupsworks.marunthagam.modules.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow the table (V202612121400). The messages repeat the service's; {@code toString} hides the number. */
public record SupplierBankRequest(
        @NotBlank(message = "Enter the account holder's name.") @Size(max = 200) String holderName,
        @NotBlank(message = "Enter an 11-character IFSC like HDFC0001234.") @Pattern(regexp = "\\s*[A-Za-z]{4}0[A-Za-z0-9]{6}\\s*", message = "Enter an 11-character IFSC like HDFC0001234.") String ifsc,
        @Size(max = 200) String bankName,
        @Size(max = 200) String branchName,
        @Size(max = 100) String upiId,
        @NotBlank(message = "Enter an account number of 9 to 18 digits.") @Pattern(regexp = "\\s*[0-9]{9,18}\\s*", message = "Enter an account number of 9 to 18 digits.") String accountNumber,
        @NotBlank(message = "Type the account number again.") @Size(max = 20) String confirmAccountNumber) {
    @Override
    public String toString() {
        return "SupplierBankRequest[ifsc=" + ifsc + "]";
    }
}
