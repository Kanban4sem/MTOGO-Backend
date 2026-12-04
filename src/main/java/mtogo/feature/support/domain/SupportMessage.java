package mtogo.feature.support.domain;

import java.time.Instant;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "support_messages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SupportMessage
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long conversationId;
    @Column(nullable = false)
    private Long authorId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private SupportMessageSender sender;
    @Column(nullable = false, length = 4000)
    private String message;
    @Column(nullable = false)
    private Instant sentAt;

    SupportMessage(Long conversationId, Long authorId, SupportMessageSender sender, String message, Instant sentAt)
    {
        this.conversationId = conversationId;
        this.authorId = authorId;
        this.sender = sender;
        this.message = message;
        this.sentAt = sentAt;
    }
}
