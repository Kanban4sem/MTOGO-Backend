package mtogo.feature.user.data;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import mtogo.feature.role.domain.RoleName;
import mtogo.feature.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long>
{
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);

    @Query("select u from User u join fetch u.profile where u.restaurant is not null and u.role.name = :role order by u.id")
    List<User> findRestaurantManagersWithProfiles(@Param("role") RoleName role);

    boolean existsByIdAndRestaurant_IdAndRole_NameAndIsActiveTrue(Long id, Long restaurantId, RoleName role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.sessionVersion = u.sessionVersion + 1 where u.id = :id")
    int revokeSessions(@Param("id") Long id);
}
