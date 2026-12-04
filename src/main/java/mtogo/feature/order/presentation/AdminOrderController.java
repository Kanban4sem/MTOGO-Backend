package mtogo.feature.order.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import mtogo.feature.order.domain.OrderService;
import mtogo.feature.order.domain.OrderStatus;
import mtogo.feature.order.presentation.dto.response.AdminOrderSummaryDTO;
import mtogo.feature.order.presentation.dto.response.PageDTO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/admin/orders")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin orders", description = "Browsing orders across restaurants")
public class AdminOrderController
{
    private final OrderService orders;

    public AdminOrderController(OrderService orders)
    {
        this.orders = orders;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List orders for an admin, newest first", description = "Restaurant and current status filters can be combined.")
    public PageDTO<AdminOrderSummaryDTO> getAll(@RequestParam(required = false) @Positive Long restaurantId,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "1") @Min(1) @Parameter(description = "The page number, from 1", example = "1") int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) @Parameter(description = "The most orders on the page", example = "10") int size)
    {
        return orders.getAdminOrders(restaurantId, status, page, size);
    }
}
