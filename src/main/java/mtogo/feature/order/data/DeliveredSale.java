package mtogo.feature.order.data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A delivered order's total, which counts towards its restaurant's sales from
 * when it was delivered.
 */
public record DeliveredSale(Long restaurantId, Instant deliveredAt, BigDecimal total)
{
}
