package mtogo.feature.support.domain;

import java.time.Instant;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mtogo.exceptions.ConflictException;

@Entity
@Table(name = "support_conversations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SupportConversation
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long userId;
    private Long restaurantId;
    @Column(nullable = false, length = 120)
    private String subject;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private SupportConversationStatus status = SupportConversationStatus.OPEN;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;
    private Instant closedAt;
    private Long closedByAdminId;

    SupportConversation(Long userId, Long restaurantId, String subject, Instant createdAt)
    {
        this.userId = userId;
        this.restaurantId = restaurantId;
        this.subject = subject;
        this.createdAt = createdAt;
        updatedAt = createdAt;
    }

    SupportMessage addMessage(Long authorId, SupportMessageSender sender, String message, Instant sentAt)
    {
        if (status == SupportConversationStatus.CLOSED)
        {
            throw new ConflictException("The support conversation is closed");
        }
        updatedAt = sentAt;
        return new SupportMessage(id, authorId, sender, message, sentAt);
    }

    void close(Long adminId, Instant time)
    {
        if (status == SupportConversationStatus.OPEN)
        {
            status = SupportConversationStatus.CLOSED;
            closedAt = time;
            closedByAdminId = adminId;
            updatedAt = time;
        }
    }
}
