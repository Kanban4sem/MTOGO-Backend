package mtogo.feature.order.presentation;

import java.security.Principal;
import java.util.List;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import mtogo.feature.order.domain.OrderService;
import mtogo.feature.order.domain.OrderStatus;
import mtogo.feature.order.presentation.dto.request.UpdateRestaurantOrderStatusDTO;
import mtogo.feature.order.presentation.dto.response.PageDTO;
import mtogo.feature.order.presentation.dto.response.RestaurantOrderDTO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/restaurant/orders")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Restaurant orders", description = "Reading and preparing orders as a restaurant")
public class RestaurantOrderController
{
    private final OrderService orders;

    public RestaurantOrderController(OrderService orders)
    {
        this.orders = orders;
    }

    // Deprecated: answers the old full list until #113 removes it. Hidden from the
    // API documentation, because springdoc merges it with the paged handler on the
    // same path into one operation without the page's response.
    @GetMapping(params = "!page")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Hidden
    public List<RestaurantOrderDTO> getAll(Principal principal)
    {
        return orders.getRestaurantOrders(Long.valueOf(principal.getName()));
    }

    @GetMapping(params = "page")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary = "List one page of the authenticated restaurant's orders, newest first, in every status or in one", description = "A request without page still answers every order as a JSON array, as before, until the frontend uses pages.")
    public PageDTO<RestaurantOrderDTO> getPage(
            @RequestParam @Min(1) @Parameter(description = "The page number, from 1", example = "1") int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) @Parameter(description = "The most orders on the page", example = "10") int size,
            @RequestParam(required = false) @Parameter(description = "Only orders in this status. Without it, every status") OrderStatus status,
            Principal principal)
    {
        return orders.getRestaurantOrders(Long.valueOf(principal.getName()), status, page, size);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary = "Accept or reject a placed order, or mark an accepted order as ready")
    @ApiResponse(responseCode = "400", description = "The order ID or requested status is invalid")
    @ApiResponse(responseCode = "404", description = "The order is unavailable to the restaurant")
    @ApiResponse(responseCode = "409", description = "The order's current status does not allow the requested change")
    public RestaurantOrderDTO updateStatus(@PathVariable Long id,
            @Valid @RequestBody UpdateRestaurantOrderStatusDTO request, Principal principal)
    {
        return orders.updateRestaurantOrderStatus(Long.valueOf(principal.getName()), id, request);
    }
}
