package mtogo.feature.user.presentation.dto.response;

import mtogo.feature.user.domain.DeliveryAgentApplicationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

public record DeliveryAgentApplicationDTO(Long id, String email, String firstName, String lastName, String phoneNumber,
        @Schema(nullable = true, description = "Null for legacy applications") String title,
        @Schema(nullable = true, description = "Null for legacy applications") String description,
        DeliveryAgentApplicationStatus status, @Schema(nullable = true) String rejectionReason)
{
}
