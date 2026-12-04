package mtogo.feature.restaurant.presentation.dto.request;

import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DeactivateRestaurantDTO(
        @NotNull @Size(min = 1, max = 10) List<@NotBlank @Size(max = 1000) String> reasons)
{
}
