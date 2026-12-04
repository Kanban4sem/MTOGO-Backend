package mtogo.feature.support.domain;

import mtogo.feature.support.presentation.dto.response.SupportConversationDTO;
import mtogo.feature.support.presentation.dto.response.SupportMessageDTO;
import org.springframework.stereotype.Component;

@Component
public class SupportMapper
{
    SupportConversationDTO toDTO(SupportConversation conversation)
    {
        return new SupportConversationDTO(conversation.getId(), conversation.getUserId(),
                conversation.getRestaurantId(), conversation.getSubject(), conversation.getStatus(),
                conversation.getCreatedAt(), conversation.getUpdatedAt(), conversation.getClosedAt(),
                conversation.getClosedByAdminId());
    }

    SupportMessageDTO toDTO(SupportMessage message)
    {
        return new SupportMessageDTO(message.getId(), message.getAuthorId(), message.getSender(), message.getMessage(),
                message.getSentAt());
    }
}
