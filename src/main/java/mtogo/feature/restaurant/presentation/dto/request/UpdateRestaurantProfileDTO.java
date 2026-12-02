package mtogo.feature.restaurant.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateRestaurantProfileDTO(@NotBlank @Size(max = 100) String name)
{
}
