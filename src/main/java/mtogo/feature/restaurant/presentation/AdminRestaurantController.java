package mtogo.feature.restaurant.presentation;

import java.security.Principal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import mtogo.feature.restaurant.domain.RestaurantManagementService;
import mtogo.feature.restaurant.presentation.dto.request.DeactivateRestaurantDTO;
import mtogo.feature.restaurant.presentation.dto.response.RestaurantDeactivationDTO;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/admin/restaurants/{restaurantId}/deactivations")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin restaurants", description = "Restaurant deactivation by admins")
public class AdminRestaurantController
{
    private final RestaurantManagementService restaurants;

    public AdminRestaurantController(RestaurantManagementService restaurants)
    {
        this.restaurants = restaurants;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Deactivate a restaurant and record the reasons")
    @ApiResponse(responseCode = "201", description = "The restaurant was deactivated")
    @ApiResponse(responseCode = "400", description = "The restaurant ID or reasons are invalid")
    @ApiResponse(responseCode = "404", description = "The restaurant does not exist")
    @ApiResponse(responseCode = "409", description = "An admin has already deactivated the restaurant")
    public RestaurantDeactivationDTO deactivate(@PathVariable @Positive Long restaurantId,
            @Valid @RequestBody DeactivateRestaurantDTO request, Principal principal)
    {
        return restaurants.deactivate(restaurantId, Long.valueOf(principal.getName()), request);
    }
}
