package mtogo.feature.restaurant.domain;

import mtogo.exceptions.ConflictException;
import mtogo.exceptions.NotFoundException;
import mtogo.feature.restaurant.data.RestaurantRepository;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantActivationDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantOrderAcceptanceDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantProfileDTO;
import mtogo.feature.restaurant.presentation.dto.response.ManagedRestaurantDTO;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.domain.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestaurantManagementService
{
    private final RestaurantRepository restaurants;
    private final UserRepository users;
    private final RestaurantMapper mapper;

    public RestaurantManagementService(RestaurantRepository restaurants, UserRepository users, RestaurantMapper mapper)
    {
        this.restaurants = restaurants;
        this.users = users;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ManagedRestaurantDTO getProfile(Long userId)
    {
        return users.findById(userId).map(User::getRestaurant).map(mapper::toManagedDTO)
                .orElseThrow(RestaurantManagementService::missingRestaurant);
    }

    @Transactional
    public ManagedRestaurantDTO updateProfile(Long userId, UpdateRestaurantProfileDTO request)
    {
        Restaurant restaurant = getRestaurantForUpdate(userId);
        mapper.updateProfile(restaurant, request);
        return mapper.toManagedDTO(restaurant);
    }

    @Transactional
    public ManagedRestaurantDTO updateOrderAcceptance(Long userId, UpdateRestaurantOrderAcceptanceDTO request)
    {
        Restaurant restaurant = getRestaurantForUpdate(userId);
        restaurant.setAcceptingOrders(request.acceptsOrders());
        return mapper.toManagedDTO(restaurant);
    }

    @Transactional
    public ManagedRestaurantDTO updateActivation(Long userId, UpdateRestaurantActivationDTO request)
    {
        Restaurant restaurant = getRestaurantForUpdate(userId);
        if (restaurant.getActivation() == RestaurantActivation.DEACTIVATED_BY_ADMIN)
        {
            if (request.active())
            {
                throw new ConflictException("An admin deactivated this restaurant");
            }
            return mapper.toManagedDTO(restaurant);
        }

        restaurant.setActivation(
                request.active() ? RestaurantActivation.ACTIVE : RestaurantActivation.DEACTIVATED_BY_RESTAURANT);
        return mapper.toManagedDTO(restaurant);
    }

    private Restaurant getRestaurantForUpdate(Long userId)
    {
        Long restaurantId = users.findById(userId).map(User::getRestaurant).map(Restaurant::getId)
                .orElseThrow(RestaurantManagementService::missingRestaurant);
        return restaurants.findByIdForUpdate(restaurantId).orElseThrow(RestaurantManagementService::missingRestaurant);
    }

    private static NotFoundException missingRestaurant()
    {
        return new NotFoundException("Restaurant not found for the authenticated user");
    }
}
