package mtogo.feature.restaurant.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SaveMenuDTO(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
        @Schema(description = "Whether customers can see this menu when the restaurant accepts orders") @NotNull Boolean active)
{
}
