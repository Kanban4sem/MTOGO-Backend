package mtogo.feature.order.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import mtogo.feature.order.domain.OrderStatus;

public record UpdateRestaurantOrderStatusDTO(@NotNull @SetByRestaurant @Schema(allowableValues =
{
        "ACCEPTED", "REJECTED", "READY"}) OrderStatus status){
}
