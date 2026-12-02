package mtogo.feature.restaurant.presentation.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import mtogo.feature.restaurant.domain.RestaurantActivation;

public record ManagedRestaurantDTO(Long id, String name,
        @JsonProperty("acceptsOrders") @Schema(description = "Saved order acceptance setting, used when the restaurant is active", example = "true") boolean isAcceptingOrders,
        RestaurantActivation activation)
{
}
