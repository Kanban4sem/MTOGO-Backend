package mtogo.feature.user.presentation.dto.response;

import mtogo.feature.user.domain.DeliveryAgentApplicationStatus;

public record DeliveryAgentApplicationDTO(Long id, String email, String firstName, String lastName, String phoneNumber,
        DeliveryAgentApplicationStatus status)
{
}
