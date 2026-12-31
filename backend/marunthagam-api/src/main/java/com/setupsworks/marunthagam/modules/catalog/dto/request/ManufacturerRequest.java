package com.setupsworks.marunthagam.modules.catalog.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The whole set of values, to add or to change; blank text clears a field and no {@code active} means active. Limits
 * follow manufacturer (V202612011900): name 1–200, GSTIN 15 characters in the GSTIN shape (the service does the PAN,
 * check-character and state checks), phone an Indian mobile number, email up to 254, address up to 300.
 */
public record ManufacturerRequest(
        @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String name,
        @NotNull Boolean manufacturer,
        @NotNull Boolean marketer,
        @Pattern(regexp = "\\s*([0-9]{2}[A-Za-z]{5}[0-9]{4}[A-Za-z][1-9A-Za-z][Zz][0-9A-Za-z])?\\s*",
                message = "is not a GSTIN") String gstin,
        @Size(max = 100) @Pattern(regexp = NO_CONTROL) String contactPerson,
        @Pattern(regexp = "\\s*([6-9][0-9]{9})?\\s*", message = "must be 10 digits starting with 6-9") String phone,
        @Size(max = 254) @Email String email,
        @Size(max = 300) @Pattern(regexp = NO_CONTROL) String address,
        Boolean active) {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
}
