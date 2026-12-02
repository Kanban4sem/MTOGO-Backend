package mtogo.security;

import mtogo.feature.user.presentation.dto.response.UserDTO;
import org.springframework.security.core.AuthenticatedPrincipal;

public record AuthenticatedAccount(UserDTO user) implements AuthenticatedPrincipal
{
    @Override
    public String getName()
    {
        return user.id().toString();
    }
}
