package mtogo.feature.support.presentation.dto.response;

import java.time.Instant;
import mtogo.feature.support.domain.SupportMessageSender;

public record SupportMessageDTO(Long id, Long authorId, SupportMessageSender sender, String message, Instant sentAt)
{
}
