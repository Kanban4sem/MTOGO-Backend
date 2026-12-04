package mtogo.feature.support.data;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import mtogo.feature.support.domain.SupportConversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SupportConversationRepository extends JpaRepository<SupportConversation, Long>
{
    Page<SupportConversation> findAllByOrderByUpdatedAtDescIdDesc(Pageable pageable);

    Page<SupportConversation> findAllByUserIdOrderByUpdatedAtDescIdDesc(Long userId, Pageable pageable);

    Optional<SupportConversation> findByIdAndUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SupportConversation> findLockedById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SupportConversation> findLockedByIdAndUserId(Long id, Long userId);
}
