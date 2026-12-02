package mtogo.feature.user.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "delivery_agent_applications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliveryAgentApplication
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(nullable = false, length = 100)
    private String firstName;
    @Column(nullable = false, length = 100)
    private String lastName;
    @Column(nullable = false, length = 30)
    private String phoneNumber;
    @Column(length = 100)
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private DeliveryAgentApplicationStatus status = DeliveryAgentApplicationStatus.PENDING;

    DeliveryAgentApplication(String email, String firstName, String lastName, String phoneNumber, String passwordHash)
    {
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.phoneNumber = phoneNumber;
        this.passwordHash = passwordHash;
    }

    void decide(DeliveryAgentApplicationStatus decision)
    {
        status = decision;
        passwordHash = null;
    }
}
