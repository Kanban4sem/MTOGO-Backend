package mtogo.feature.support.data;

import mtogo.feature.support.domain.SupportMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupportMessageRepository extends JpaRepository<SupportMessage, Long>
{
    Page<SupportMessage> findAllByConversationIdOrderByIdAsc(Long conversationId, Pageable pageable);
}
