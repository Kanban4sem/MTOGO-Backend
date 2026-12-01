package mtogo.feature.user.domain;

import mtogo.feature.role.domain.RoleName;
import mtogo.feature.user.presentation.dto.request.RegisterUserDTO;

/**
 * A user created on startup with their role's seed password (ADR-006). The
 * registration holds the profile only. Its password fields stay empty, because
 * seeded users get their role's seed password.
 */
public record SeededUser(RoleName role, RegisterUserDTO registration, String restaurantName)
{
    public static SeededUser customer(String firstName, String lastName, String email, String phoneNumber,
            String postalCode, String city)
    {
        return new SeededUser(RoleName.CUSTOMER, new RegisterUserDTO(firstName, lastName, email, null, null,
                phoneNumber, null, postalCode, city, "Denmark"), null);
    }

    public static SeededUser restaurant(String firstName, String lastName, String email, String phoneNumber,
            String restaurantName)
    {
        return new SeededUser(RoleName.RESTAURANT, profileOnly(firstName, lastName, email, phoneNumber),
                restaurantName);
    }

    public static SeededUser deliveryAgent(String firstName, String lastName, String email, String phoneNumber)
    {
        return new SeededUser(RoleName.DELIVERY_AGENT, profileOnly(firstName, lastName, email, phoneNumber), null);
    }

    public static SeededUser admin(String firstName, String lastName, String email, String phoneNumber)
    {
        return new SeededUser(RoleName.ADMIN, profileOnly(firstName, lastName, email, phoneNumber), null);
    }

    public String email()
    {
        return registration.email();
    }

    private static RegisterUserDTO profileOnly(String firstName, String lastName, String email, String phoneNumber)
    {
        return new RegisterUserDTO(firstName, lastName, email, null, null, phoneNumber, null, null, null, null);
    }
}
