package mtogo.feature.restaurant.presentation;

import java.security.Principal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import mtogo.feature.restaurant.domain.RestaurantManagementService;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantActivationDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantOrderAcceptanceDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantProfileDTO;
import mtogo.feature.restaurant.presentation.dto.response.ManagedRestaurantDTO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/restaurant")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Restaurant management", description = "Profile and settings for the authenticated restaurant manager's restaurant")
@ApiResponse(responseCode = "404", description = "The authenticated user has no restaurant")
public class RestaurantManagementController
{
    private final RestaurantManagementService restaurants;

    public RestaurantManagementController(RestaurantManagementService restaurants)
    {
        this.restaurants = restaurants;
    }

    @GetMapping("/profile")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary = "Get the authenticated restaurant manager's profile and settings")
    public ManagedRestaurantDTO getProfile(Principal principal)
    {
        return restaurants.getProfile(Long.valueOf(principal.getName()));
    }

    @PutMapping("/profile")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary = "Update the restaurant's profile")
    @ApiResponse(responseCode = "400", description = "The restaurant name is missing or invalid")
    public ManagedRestaurantDTO updateProfile(@Valid @RequestBody UpdateRestaurantProfileDTO request,
            Principal principal)
    {
        return restaurants.updateProfile(Long.valueOf(principal.getName()), request);
    }

    @PutMapping("/order-acceptance")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary = "Update whether the restaurant accepts orders while active")
    @ApiResponse(responseCode = "400", description = "The acceptsOrders setting is missing or invalid")
    public ManagedRestaurantDTO updateOrderAcceptance(@Valid @RequestBody UpdateRestaurantOrderAcceptanceDTO request,
            Principal principal)
    {
        return restaurants.updateOrderAcceptance(Long.valueOf(principal.getName()), request);
    }

    @PutMapping("/activation")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary = "Deactivate the restaurant or reverse its self-deactivation")
    @ApiResponse(responseCode = "400", description = "The active setting is missing or invalid")
    @ApiResponse(responseCode = "409", description = "The restaurant was deactivated by an admin")
    public ManagedRestaurantDTO updateActivation(@Valid @RequestBody UpdateRestaurantActivationDTO request,
            Principal principal)
    {
        return restaurants.updateActivation(Long.valueOf(principal.getName()), request);
    }
}
