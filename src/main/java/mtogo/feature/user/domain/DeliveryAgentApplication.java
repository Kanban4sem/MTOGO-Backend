package mtogo.feature.user.domain;

import java.time.Instant;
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
    @Column(length = 30)
    private String phoneNumber;
    @Column(length = 100)
    private String passwordHash;
    private Long customerId;
    @Column(length = 120)
    private String title;
    @Column(length = 2000)
    private String description;
    @Column(length = 1000)
    private String rejectionReason;
    private Instant rejectedAt;
    @Column(name = "is_notification_read", nullable = false)
    private boolean isNotificationRead;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private DeliveryAgentApplicationStatus status = DeliveryAgentApplicationStatus.PENDING;

    DeliveryAgentApplication(User customer, String title, String description)
    {
        customerId = customer.getId();
        email = customer.getEmail();
        firstName = customer.getProfile().getFirstName();
        lastName = customer.getProfile().getLastName();
        phoneNumber = customer.getProfile().getPhoneNumber();
        this.title = title;
        this.description = description;
    }

    void approve()
    {
        status = DeliveryAgentApplicationStatus.APPROVED;
        passwordHash = null;
    }

    void reject(String reason, Instant changedAt)
    {
        status = DeliveryAgentApplicationStatus.REJECTED;
        passwordHash = null;
        rejectionReason = reason;
        rejectedAt = customerId == null ? null : changedAt;
    }

    void markNotificationRead()
    {
        isNotificationRead = true;
    }
}
