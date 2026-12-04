package mtogo.feature.order.presentation.dto.response;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import mtogo.feature.restaurant.domain.RestaurantActivation;

// The figures sit next to the restaurant's fields in JSON, so a row reads like the total.
public record RestaurantFiguresDTO(Long id, String name, @JsonProperty("acceptsOrders") boolean isAcceptingOrders,
        RestaurantActivation activation, List<RestaurantManagerContactDTO> managers,
        @JsonUnwrapped DashboardFiguresDTO figures)
{
}
