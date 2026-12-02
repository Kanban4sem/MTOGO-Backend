package mtogo.feature.user.data;

import java.util.Optional;
import java.util.List;
import jakarta.persistence.LockModeType;
import mtogo.feature.user.domain.DeliveryAgentApplication;
import mtogo.feature.user.domain.DeliveryAgentApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryAgentApplicationRepository extends JpaRepository<DeliveryAgentApplication, Long>
{
    boolean existsByCustomerIdAndStatus(Long customerId, DeliveryAgentApplicationStatus status);

    Optional<DeliveryAgentApplication> findFirstByCustomerIdOrderByIdDesc(Long customerId);

    List<DeliveryAgentApplication> findAllByCustomerIdAndRejectedAtIsNotNullOrderByRejectedAtDescIdDesc(
            Long customerId);

    Optional<DeliveryAgentApplication> findByIdAndCustomerIdAndRejectedAtIsNotNull(Long id, Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select application from DeliveryAgentApplication application where application.id = :id")
    Optional<DeliveryAgentApplication> findByIdForUpdate(@Param("id") Long id);
}
