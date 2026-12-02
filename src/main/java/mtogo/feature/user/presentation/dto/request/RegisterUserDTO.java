package mtogo.feature.user.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import mtogo.feature.address.presentation.dto.request.AddressFieldPaths;
import mtogo.feature.address.presentation.dto.request.AddressFieldRules;

public record RegisterUserDTO(@NotBlank @Size(max = 100) String firstName, @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(min = 8, max = 72) String password,
        @NotBlank @Size(min = 8, max = 72) String confirmPassword, @Size(max = 30) String phoneNumber,
        @Pattern(regexp = "da|en") String preferredLanguage,
        @Size(max = 20) @Pattern(regexp = "\\s*(\\d{4})?\\s*", message = "must be a Danish postal code of four digits") @Schema(description = "Danish postal code", example = "2900") String postalCode,
        @Size(max = 100) @Schema(description = AddressFieldRules.CITY_DESCRIPTION, example = "Hellerup") String city,
        @Size(max = 100) @Pattern(regexp = "(?i)\\s*(denmark|danmark)?\\s*", message = "must be Denmark") @Schema(description = "Denmark or Danmark, in any case. Stored as Denmark", example = "Denmark") String country)
{
    public static final AddressFieldPaths POSTAL_AREA_PATHS = AddressFieldPaths.TOP_LEVEL;
}
