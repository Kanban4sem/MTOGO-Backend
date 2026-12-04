package mtogo.feature.order.presentation.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import mtogo.feature.order.domain.OrderStatus;

public record AdminOrderSummaryDTO(Long id, Long restaurantId, String restaurantName, OrderStatus status,
        StatusNameDTO statusName, Instant placedAt, BigDecimal total)
{
}
