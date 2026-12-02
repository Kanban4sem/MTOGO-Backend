package mtogo.feature.restaurant.presentation;

import java.security.Principal;
import java.util.List;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import mtogo.feature.restaurant.domain.MenuManagementService;
import mtogo.feature.restaurant.presentation.dto.request.SaveMenuDTO;
import mtogo.feature.restaurant.presentation.dto.request.SaveMenuItemDTO;
import mtogo.feature.restaurant.presentation.dto.request.UpdateMenuItemAvailabilityDTO;
import mtogo.feature.restaurant.presentation.dto.response.ManagedMenuDTO;
import mtogo.feature.restaurant.presentation.dto.response.MenuItemDTO;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/restaurant-management/restaurants/{restaurantId}/menus")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Menu management", description = "Managers edit their own restaurant's menus and admins can edit any restaurant's menus")
public class MenuManagementController
{
    private final MenuManagementService menus;

    public MenuManagementController(MenuManagementService menus)
    {
        this.menus = menus;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "List all menus and items for the restaurant, including those hidden from customers")
    @ApiResponse(responseCode = "404", description = "Restaurant not found")
    public List<ManagedMenuDTO> getMenus(@PathVariable Long restaurantId, Principal principal)
    {
        return menus.getMenus(Long.valueOf(principal.getName()), restaurantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Create a menu for the restaurant")
    @ApiResponse(responseCode = "201", description = "Menu created")
    @ApiResponse(responseCode = "400", description = "Invalid menu fields")
    @ApiResponse(responseCode = "404", description = "Restaurant not found")
    public ManagedMenuDTO createMenu(@PathVariable Long restaurantId, @Valid @RequestBody SaveMenuDTO request,
            Principal principal)
    {
        return menus.createMenu(Long.valueOf(principal.getName()), restaurantId, request);
    }

    @PutMapping("/{menuId}")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Replace the menu's name, description and active setting")
    @ApiResponse(responseCode = "400", description = "Invalid menu fields")
    @ApiResponse(responseCode = "404", description = "Restaurant or menu not found")
    public ManagedMenuDTO updateMenu(@PathVariable Long restaurantId, @PathVariable Long menuId,
            @Valid @RequestBody SaveMenuDTO request, Principal principal)
    {
        return menus.updateMenu(Long.valueOf(principal.getName()), restaurantId, menuId, request);
    }

    @PostMapping("/{menuId}/items")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Add an item to the menu")
    @ApiResponse(responseCode = "201", description = "Menu item created")
    @ApiResponse(responseCode = "400", description = "Invalid menu item fields")
    @ApiResponse(responseCode = "404", description = "Restaurant or menu not found")
    public MenuItemDTO createItem(@PathVariable Long restaurantId, @PathVariable Long menuId,
            @Valid @RequestBody SaveMenuItemDTO request, Principal principal)
    {
        return menus.createItem(Long.valueOf(principal.getName()), restaurantId, menuId, request);
    }

    @PutMapping("/{menuId}/items/{itemId}")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Replace an item's menu details and availability")
    @ApiResponse(responseCode = "400", description = "Invalid menu item fields")
    @ApiResponse(responseCode = "404", description = "Restaurant, menu or item not found")
    public MenuItemDTO updateItem(@PathVariable Long restaurantId, @PathVariable Long menuId, @PathVariable Long itemId,
            @Valid @RequestBody SaveMenuItemDTO request, Principal principal)
    {
        return menus.updateItem(Long.valueOf(principal.getName()), restaurantId, menuId, itemId, request);
    }

    @PutMapping("/{menuId}/items/{itemId}/availability")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Change whether an item is available to order")
    @ApiResponse(responseCode = "400", description = "Missing or invalid availability")
    @ApiResponse(responseCode = "404", description = "Restaurant, menu or item not found")
    public MenuItemDTO updateAvailability(@PathVariable Long restaurantId, @PathVariable Long menuId,
            @PathVariable Long itemId, @Valid @RequestBody UpdateMenuItemAvailabilityDTO request, Principal principal)
    {
        return menus.updateAvailability(Long.valueOf(principal.getName()), restaurantId, menuId, itemId, request);
    }
}
