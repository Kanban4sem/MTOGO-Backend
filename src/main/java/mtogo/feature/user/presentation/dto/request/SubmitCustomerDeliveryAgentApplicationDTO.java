package mtogo.feature.user.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubmitCustomerDeliveryAgentApplicationDTO(@NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 2000) String description)
{
    public SubmitCustomerDeliveryAgentApplicationDTO {
        title = title == null ? null : title.strip();
        description = description == null ? null : description.strip();
    }
}
