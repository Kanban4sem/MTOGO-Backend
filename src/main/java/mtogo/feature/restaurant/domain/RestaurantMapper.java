package mtogo.feature.restaurant.domain;

import java.util.List;
import mtogo.feature.restaurant.presentation.dto.request.SaveMenuDTO;
import mtogo.feature.restaurant.presentation.dto.request.SaveMenuItemDTO;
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

    public ManagedRestaurantDTO toManagedDTO(Restaurant restaurant, List<String> deactivationReasons)
    {
        return new ManagedRestaurantDTO(restaurant.getId(), restaurant.getName(), restaurant.isAcceptingOrders(),
                restaurant.getActivation(), List.copyOf(deactivationReasons));
    }

    public RestaurantDeactivationDTO toDeactivationDTO(RestaurantDeactivation deactivation)
    {
        return new RestaurantDeactivationDTO(deactivation.getId(), deactivation.getRestaurantId(),
                deactivation.getAdminId(), deactivation.getDeactivatedAt(), List.copyOf(deactivation.getReasons()));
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

    public ManagedMenuDTO toManagedDTO(Menu menu, List<MenuItem> items)
    {
        return new ManagedMenuDTO(menu.getId(), menu.getRestaurant().getId(), menu.getName(), menu.getDescription(),
                menu.isActive(), items.stream().map(this::toDTO).toList());
    }

    public void updateMenu(Menu menu, SaveMenuDTO request)
    {
        menu.setName(request.name().strip());
        menu.setDescription(request.description());
        menu.setActive(request.active());
    }

    public void updateMenuItem(MenuItem item, SaveMenuItemDTO request)
    {
        item.setName(request.name().strip());
        item.setDescription(request.description());
        item.setPrice(request.price());
        item.setImageUrl(request.imageUrl());
        item.setAvailable(request.available());
    }

    public MenuItemDTO toDTO(MenuItem item)
    {
        return new MenuItemDTO(item.getId(), item.getName(), item.getDescription(), item.getPrice(), item.getImageUrl(),
                item.isAvailable());
    }
}
