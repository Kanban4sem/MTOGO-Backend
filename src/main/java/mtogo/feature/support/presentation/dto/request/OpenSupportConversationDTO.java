package mtogo.feature.support.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OpenSupportConversationDTO(@NotBlank @Size(max = 120) String subject,
        @NotBlank @Size(max = 4000) String message)
{
}
