package mtogo.feature.user.data;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import mtogo.feature.user.domain.DeliveryAgentApplication;
import mtogo.feature.user.domain.DeliveryAgentApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryAgentApplicationRepository extends JpaRepository<DeliveryAgentApplication, Long>
{
    boolean existsByEmailAndStatus(String email, DeliveryAgentApplicationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select application from DeliveryAgentApplication application where application.id = :id")
    Optional<DeliveryAgentApplication> findByIdForUpdate(@Param("id") Long id);
}
