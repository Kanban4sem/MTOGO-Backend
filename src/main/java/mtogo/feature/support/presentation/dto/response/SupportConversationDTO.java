package mtogo.feature.support.presentation.dto.response;

import java.time.Instant;
import io.swagger.v3.oas.annotations.media.Schema;
import mtogo.feature.support.domain.SupportConversationStatus;

public record SupportConversationDTO(Long id,
        @Schema(description = "The account whose conversation this is", example = "42") Long userId, Long restaurantId,
        String subject, SupportConversationStatus status, Instant createdAt, Instant updatedAt, Instant closedAt,
        Long closedByAdminId)
{
}
