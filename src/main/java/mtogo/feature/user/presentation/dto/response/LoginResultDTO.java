package mtogo.feature.user.presentation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(oneOf = {AuthenticatedUserDTO.class, RoleSelectionDTO.class})
public sealed interface LoginResultDTO permits AuthenticatedUserDTO, RoleSelectionDTO
{
}
