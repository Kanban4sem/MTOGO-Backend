package mtogo.feature.user.presentation.dto.request;

import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.media.Schema;
import mtogo.feature.role.domain.RoleName;

public record SelectLoginRoleDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String roleSelectionToken,
        @NotNull RoleName role)
{
}
