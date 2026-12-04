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
import mtogo.feature.order.domain.DeliveryAgentOrderView;
import mtogo.feature.order.domain.OrderService;
import mtogo.feature.order.presentation.dto.request.UpdateDeliveryAgentOrderDTO;
import mtogo.feature.order.presentation.dto.response.DeliveryAgentOrderDTO;
import mtogo.feature.order.presentation.dto.response.PageDTO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/delivery-agent/orders")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Delivery agent orders", description = "Taking, collecting and delivering orders")
public class DeliveryAgentOrderController
{
    private final OrderService orders;

    public DeliveryAgentOrderController(OrderService orders)
    {
        this.orders = orders;
    }

    // Deprecated: answers the old full list until #113 removes it. Hidden from the
    // API documentation, because springdoc merges it with the paged handler on the
    // same path into one operation without the page's response.
    @GetMapping(params = "!page")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    @Hidden
    public List<DeliveryAgentOrderDTO> getAll(Principal principal)
    {
        return orders.getDeliveryAgentOrders(Long.valueOf(principal.getName()));
    }

    @GetMapping(params = "page")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    @Operation(summary = "List one page of one view of the authenticated agent's orders, newest first", description = "A request without page still answers every order as a JSON array, as before, until the frontend uses pages.")
    public PageDTO<DeliveryAgentOrderDTO> getPage(
            @RequestParam @Min(1) @Parameter(description = "The page number, from 1", example = "1") int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) @Parameter(description = "The most orders on the page", example = "10") int size,
            @RequestParam @Parameter(description = "UNASSIGNED: ready orders no agent has taken. OPEN: the agent's orders in Ready or PickedUp. DELIVERED: the agent's delivered orders") DeliveryAgentOrderView view,
            Principal principal)
    {
        return orders.getDeliveryAgentOrders(Long.valueOf(principal.getName()), view, page, size);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    @Operation(summary = "Take a ready order, or mark an assigned order as picked up or delivered")
    @ApiResponse(responseCode = "400", description = "The order ID or action is invalid")
    @ApiResponse(responseCode = "404", description = "The order is unavailable to the agent")
    @ApiResponse(responseCode = "409", description = "The order is already assigned or its status prevents the action")
    public DeliveryAgentOrderDTO update(@PathVariable Long id, @Valid @RequestBody UpdateDeliveryAgentOrderDTO request,
            Principal principal)
    {
        return orders.updateDeliveryAgentOrder(Long.valueOf(principal.getName()), id, request);
    }
}
