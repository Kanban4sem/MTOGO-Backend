package mtogo.feature.restaurant.domain;

import java.util.List;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantProfileDTO;
import mtogo.feature.restaurant.presentation.dto.response.*;
import org.springframework.stereotype.Component;

@Component
public class RestaurantMapper
{
    public RestaurantDTO toDTO(Restaurant restaurant)
    {
        return new RestaurantDTO(restaurant.getId(), restaurant.getName(), restaurant.canAcceptOrders());
    }

    public ManagedRestaurantDTO toManagedDTO(Restaurant restaurant)
    {
        return new ManagedRestaurantDTO(restaurant.getId(), restaurant.getName(), restaurant.isAcceptingOrders(),
                restaurant.getActivation());
    }

    public void updateProfile(Restaurant restaurant, UpdateRestaurantProfileDTO request)
    {
        restaurant.setName(request.name().strip());
    }

    public MenuDTO toDTO(Menu menu, List<MenuItem> items)
    {
        return new MenuDTO(menu.getId(), menu.getRestaurant().getId(), menu.getName(), menu.getDescription(),
                items.stream().map(this::toDTO).toList());
    }

    public MenuItemDTO toDTO(MenuItem item)
    {
        return new MenuItemDTO(item.getId(), item.getName(), item.getDescription(), item.getPrice(), item.getImageUrl(),
                item.isAvailable());
    }
}
