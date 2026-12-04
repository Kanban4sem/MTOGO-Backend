package mtogo.feature.support.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SendSupportMessageDTO(@NotBlank @Size(max = 4000) String message)
{
}
