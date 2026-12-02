package mtogo.feature.address.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SaveDeliveryAddressDTO(
        @NotBlank @Size(max = 100) @Pattern(regexp = AddressFieldRules.STREET_PATTERN, message = AddressFieldRules.STREET_MESSAGE) @Schema(description = AddressFieldRules.STREET_DESCRIPTION, example = "Nørregade 10, 2. th") String street,
        @NotNull @Pattern(regexp = "\\d{4}") @Schema(description = "Danish postal code", example = "2900") String postalCode,
        @NotBlank @Size(max = 100) @Schema(description = AddressFieldRules.CITY_DESCRIPTION, example = "Hellerup") String city)
{
    public static final AddressFieldPaths PATHS = AddressFieldPaths.TOP_LEVEL;
}
