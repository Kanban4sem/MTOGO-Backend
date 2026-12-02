package mtogo.feature.user.presentation.dto.response;

import java.time.Instant;

public record DeliveryAgentApplicationNotificationDTO(Long id, String applicationTitle, Instant changedAt, boolean read)
{
}
