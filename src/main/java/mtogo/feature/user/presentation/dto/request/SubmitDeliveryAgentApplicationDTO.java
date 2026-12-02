package mtogo.feature.user.presentation.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubmitDeliveryAgentApplicationDTO(@NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName, @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 30) String phoneNumber, @NotBlank @Size(min = 8, max = 72) String password,
        @NotBlank @Size(min = 8, max = 72) String confirmPassword)
{
}
