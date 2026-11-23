package com.ashraf.customer.dto;

import com.ashraf.commerce.enums.AddressType;
import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Create/update payload for a saved delivery address. */
public record AddressUpsertRequest(
        @NotBlank @Size(max = 255) String street,
        @Size(max = 255) String landmark,
        @Size(max = 255) String floorOrApartment,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 100) String state,
        @NotBlank @Pattern(regexp = "^\\d{6}$", message = "Pincode must be 6 digits") String pincode,
        // The map pin riders navigate to and the 150 m handoff check measures against.
        @NotNull(message = "Drop a pin on the map so the rider can find you")
        @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal latitude,
        @NotNull(message = "Drop a pin on the map so the rider can find you")
        @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal longitude,
        AddressType addressType,
        Boolean makeDefault
) {}
