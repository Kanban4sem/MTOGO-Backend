package mtogo.feature.restaurant.presentation.dto.response;

import java.time.Instant;
import java.util.List;

public record RestaurantDeactivationDTO(Long id, Long restaurantId, Long adminId, Instant deactivatedAt,
        List<String> reasons)
{
}
