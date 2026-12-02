package mtogo.feature.user.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectDeliveryAgentApplicationDTO(@NotBlank @Size(max = 1000) String rejectionReason)
{
    public RejectDeliveryAgentApplicationDTO {
        rejectionReason = rejectionReason == null ? null : rejectionReason.strip();
    }
}
