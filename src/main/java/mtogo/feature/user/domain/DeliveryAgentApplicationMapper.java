package mtogo.feature.user.domain;

import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationNotificationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationNotificationDetailDTO;
import org.springframework.stereotype.Component;

@Component
class DeliveryAgentApplicationMapper
{
    DeliveryAgentApplicationDTO toDTO(DeliveryAgentApplication application)
    {
        return new DeliveryAgentApplicationDTO(application.getId(), application.getEmail(), application.getFirstName(),
                application.getLastName(), application.getPhoneNumber(), application.getTitle(),
                application.getDescription(), application.getStatus(), application.getRejectionReason());
    }

    DeliveryAgentApplicationNotificationDTO toNotification(DeliveryAgentApplication application)
    {
        return new DeliveryAgentApplicationNotificationDTO(application.getId(), application.getTitle(),
                application.getRejectedAt(), application.isNotificationRead());
    }

    DeliveryAgentApplicationNotificationDetailDTO toNotificationDetail(DeliveryAgentApplication application)
    {
        return new DeliveryAgentApplicationNotificationDetailDTO(application.getId(), application.getTitle(),
                application.getRejectedAt(), application.isNotificationRead(), application.getRejectionReason());
    }

    User toUser(DeliveryAgentApplication application)
    {
        UserProfile profile = new UserProfile();
        profile.setFirstName(application.getFirstName());
        profile.setLastName(application.getLastName());
        profile.setPhoneNumber(application.getPhoneNumber());
        profile.setPreferredLanguage(null);

        User user = new User();
        user.setEmail(application.getEmail());
        user.setProfile(profile);
        return user;
    }
}
