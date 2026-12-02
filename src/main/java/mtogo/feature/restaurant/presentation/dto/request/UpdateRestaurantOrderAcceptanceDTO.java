package mtogo.feature.restaurant.presentation.dto.request;

import jakarta.validation.constraints.NotNull;

public record UpdateRestaurantOrderAcceptanceDTO(@NotNull Boolean acceptsOrders)
{
}
