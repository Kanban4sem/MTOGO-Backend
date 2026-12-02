package mtogo.feature.restaurant.presentation.dto.request;

import jakarta.validation.constraints.NotNull;

public record UpdateRestaurantActivationDTO(@NotNull Boolean active)
{
}
