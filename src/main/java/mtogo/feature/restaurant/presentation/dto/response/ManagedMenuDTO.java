package mtogo.feature.restaurant.presentation.dto.response;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public record ManagedMenuDTO(Long id, Long restaurantId, String name, String description, boolean active,
        @Schema(description = "All items on this menu, including unavailable items") List<MenuItemDTO> items)
{
}
