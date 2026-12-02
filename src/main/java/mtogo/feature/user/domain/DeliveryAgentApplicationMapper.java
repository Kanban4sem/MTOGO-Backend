package mtogo.feature.user.domain;

import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationDTO;
import org.springframework.stereotype.Component;

@Component
class DeliveryAgentApplicationMapper
{
    DeliveryAgentApplicationDTO toDTO(DeliveryAgentApplication application)
    {
        return new DeliveryAgentApplicationDTO(application.getId(), application.getEmail(), application.getFirstName(),
                application.getLastName(), application.getPhoneNumber(), application.getStatus());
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
