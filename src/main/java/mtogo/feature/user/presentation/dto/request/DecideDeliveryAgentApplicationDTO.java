package mtogo.feature.user.presentation.dto.request;

import jakarta.validation.constraints.NotNull;

public record DecideDeliveryAgentApplicationDTO(@NotNull Decision decision)
{
    public enum Decision
    {
        APPROVED, REJECTED
    }
}
