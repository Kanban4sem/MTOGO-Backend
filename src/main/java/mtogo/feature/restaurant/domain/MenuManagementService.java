package mtogo.feature.restaurant.domain;

import java.util.List;
import mtogo.exceptions.NotFoundException;
import mtogo.feature.restaurant.data.MenuItemRepository;
import mtogo.feature.restaurant.data.MenuRepository;
import mtogo.feature.restaurant.data.RestaurantRepository;
import mtogo.feature.restaurant.presentation.dto.request.SaveMenuDTO;
import mtogo.feature.restaurant.presentation.dto.request.SaveMenuItemDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateMenuItemAvailabilityDTO;
import mtogo.feature.restaurant.presentation.dto.response.ManagedMenuDTO;
import mtogo.feature.restaurant.presentation.dto.response.MenuItemDTO;
import mtogo.feature.role.domain.RoleName;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.domain.User;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MenuManagementService
{
    private final RestaurantRepository restaurants;
    private final MenuRepository menus;
    private final MenuItemRepository items;
    private final UserRepository users;
    private final RestaurantMapper mapper;

    public MenuManagementService(RestaurantRepository restaurants, MenuRepository menus, MenuItemRepository items,
            UserRepository users, RestaurantMapper mapper)
    {
        this.restaurants = restaurants;
        this.menus = menus;
        this.items = items;
        this.users = users;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<ManagedMenuDTO> getMenus(Long userId, Long restaurantId)
    {
        requireAccess(userId, restaurantId);
        if (!restaurants.existsById(restaurantId))
        {
            throw missingRestaurant();
        }
        return menus.findByRestaurantIdOrderByIdAsc(restaurantId).stream().map(this::toManagedDTO).toList();
    }

    @Transactional
    public ManagedMenuDTO createMenu(Long userId, Long restaurantId, SaveMenuDTO request)
    {
        Menu menu = new Menu();
        menu.setRestaurant(lockRestaurant(userId, restaurantId));
        mapper.updateMenu(menu, request);
        return mapper.toManagedDTO(menus.save(menu), List.of());
    }

    @Transactional
    public ManagedMenuDTO updateMenu(Long userId, Long restaurantId, Long menuId, SaveMenuDTO request)
    {
        lockRestaurant(userId, restaurantId);
        Menu menu = requireMenu(restaurantId, menuId);
        mapper.updateMenu(menu, request);
        return toManagedDTO(menu);
    }

    @Transactional
    public MenuItemDTO createItem(Long userId, Long restaurantId, Long menuId, SaveMenuItemDTO request)
    {
        lockRestaurant(userId, restaurantId);
        MenuItem item = new MenuItem();
        item.setMenu(requireMenu(restaurantId, menuId));
        mapper.updateMenuItem(item, request);
        return mapper.toDTO(items.save(item));
    }

    @Transactional
    public MenuItemDTO updateItem(Long userId, Long restaurantId, Long menuId, Long itemId, SaveMenuItemDTO request)
    {
        lockRestaurant(userId, restaurantId);
        MenuItem item = requireItem(restaurantId, menuId, itemId);
        mapper.updateMenuItem(item, request);
        return mapper.toDTO(item);
    }

    @Transactional
    public MenuItemDTO updateAvailability(Long userId, Long restaurantId, Long menuId, Long itemId,
            UpdateMenuItemAvailabilityDTO request)
    {
        lockRestaurant(userId, restaurantId);
        MenuItem item = requireItem(restaurantId, menuId, itemId);
        item.setAvailable(request.available());
        return mapper.toDTO(item);
    }

    private ManagedMenuDTO toManagedDTO(Menu menu)
    {
        return mapper.toManagedDTO(menu, items.findByMenuIdOrderByIdAsc(menu.getId()));
    }

    private Restaurant lockRestaurant(Long userId, Long restaurantId)
    {
        requireAccess(userId, restaurantId);
        // Serialize edits before reading a menu or item, including changes to
        // availability alone.
        return restaurants.findByIdForUpdate(restaurantId).orElseThrow(MenuManagementService::missingRestaurant);
    }

    private void requireAccess(Long userId, Long restaurantId)
    {
        User user = users.findById(userId).orElseThrow(MenuManagementService::missingRestaurant);
        if (user.getRole().getName() == RoleName.ADMIN)
        {
            return;
        }
        if (user.getRole().getName() != RoleName.RESTAURANT || user.getRestaurant() == null
                || !restaurantId.equals(user.getRestaurant().getId()))
        {
            throw new AccessDeniedException("The restaurant is outside the authenticated user's scope");
        }
    }

    private Menu requireMenu(Long restaurantId, Long menuId)
    {
        return menus.findByIdAndRestaurantId(menuId, restaurantId)
                .orElseThrow(() -> new NotFoundException("Menu not found for the restaurant"));
    }

    private MenuItem requireItem(Long restaurantId, Long menuId, Long itemId)
    {
        return items.findByIdAndMenuIdAndMenuRestaurantId(itemId, menuId, restaurantId)
                .orElseThrow(() -> new NotFoundException("Menu item not found for the restaurant and menu"));
    }

    private static NotFoundException missingRestaurant()
    {
        return new NotFoundException("Restaurant not found");
    }
}
