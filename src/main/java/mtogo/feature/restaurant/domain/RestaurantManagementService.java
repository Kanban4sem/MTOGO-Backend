package mtogo.feature.restaurant.domain;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import mtogo.exceptions.ConflictException;
import mtogo.exceptions.NotFoundException;
import mtogo.feature.restaurant.data.RestaurantDeactivationRepository;
import mtogo.feature.restaurant.data.RestaurantRepository;
import mtogo.feature.restaurant.presentation.dto.request.DeactivateRestaurantDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantActivationDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantOrderAcceptanceDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantProfileDTO;
import mtogo.feature.restaurant.presentation.dto.response.ManagedRestaurantDTO;
import mtogo.feature.restaurant.presentation.dto.response.RestaurantDeactivationDTO;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.domain.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestaurantManagementService
{
    private final RestaurantRepository restaurants;
    private final RestaurantDeactivationRepository deactivations;
    private final UserRepository users;
    private final RestaurantMapper mapper;
    private final Clock clock;

    public RestaurantManagementService(RestaurantRepository restaurants, RestaurantDeactivationRepository deactivations,
            UserRepository users, RestaurantMapper mapper, Clock clock)
    {
        this.restaurants = restaurants;
        this.deactivations = deactivations;
        this.users = users;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ManagedRestaurantDTO getProfile(Long userId)
    {
        return users.findById(userId).map(User::getRestaurant).map(this::toManagedDTO)
                .orElseThrow(RestaurantManagementService::missingRestaurant);
    }

    @Transactional
    public ManagedRestaurantDTO updateProfile(Long userId, UpdateRestaurantProfileDTO request)
    {
        Restaurant restaurant = getRestaurantForUpdate(userId);
        mapper.updateProfile(restaurant, request);
        return toManagedDTO(restaurant);
    }

    @Transactional
    public ManagedRestaurantDTO updateOrderAcceptance(Long userId, UpdateRestaurantOrderAcceptanceDTO request)
    {
        Restaurant restaurant = getRestaurantForUpdate(userId);
        restaurant.setAcceptingOrders(request.acceptsOrders());
        return toManagedDTO(restaurant);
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
            return toManagedDTO(restaurant);
        }

        restaurant.setActivation(
                request.active() ? RestaurantActivation.ACTIVE : RestaurantActivation.DEACTIVATED_BY_RESTAURANT);
        return toManagedDTO(restaurant);
    }

    @Transactional
    public RestaurantDeactivationDTO deactivate(Long restaurantId, Long adminId, DeactivateRestaurantDTO request)
    {
        Restaurant restaurant = restaurants.findByIdForUpdate(restaurantId)
                .orElseThrow(() -> new NotFoundException("Restaurant not found"));
        if (restaurant.getActivation() == RestaurantActivation.DEACTIVATED_BY_ADMIN)
        {
            throw new ConflictException("An admin has already deactivated this restaurant");
        }

        restaurant.setActivation(RestaurantActivation.DEACTIVATED_BY_ADMIN);
        var deactivation = new RestaurantDeactivation(restaurantId, adminId,
                clock.instant().truncatedTo(ChronoUnit.MICROS), request.reasons().stream().map(String::strip).toList());
        return mapper.toDeactivationDTO(deactivations.save(deactivation));
    }

    private ManagedRestaurantDTO toManagedDTO(Restaurant restaurant)
    {
        List<String> reasons = restaurant.getActivation() == RestaurantActivation.DEACTIVATED_BY_ADMIN
                ? deactivations.findFirstByRestaurantIdOrderByIdDesc(restaurant.getId())
                        .map(RestaurantDeactivation::getReasons).orElseGet(List::of)
                : List.of();
        return mapper.toManagedDTO(restaurant, reasons);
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
