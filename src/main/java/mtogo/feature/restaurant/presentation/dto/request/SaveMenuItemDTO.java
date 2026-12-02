package mtogo.feature.restaurant.presentation.dto.request;

import java.math.BigDecimal;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record SaveMenuItemDTO(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
        @Schema(description = "Price in DKK", example = "89.95") @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal price,
        @Schema(description = "HTTP(S) URL or a path from the frontend origin", example = "/images/meal.jpg") @NotBlank @Size(max = 500) @ImageReference String imageUrl,
        @NotNull Boolean available)
{
}
