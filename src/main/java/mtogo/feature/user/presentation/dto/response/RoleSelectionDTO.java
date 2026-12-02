package mtogo.feature.user.presentation.dto.response;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;
import mtogo.feature.role.domain.RoleName;

public record RoleSelectionDTO(
        @Schema(description = "Short-lived token for POST /v1/users/login/role", requiredMode = Schema.RequiredMode.REQUIRED) String roleSelectionToken,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RoleName> roles) implements LoginResultDTO
{
}
