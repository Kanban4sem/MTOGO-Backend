package mtogo.feature.restaurant.data;

import java.util.Optional;
import mtogo.feature.restaurant.domain.RestaurantDeactivation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantDeactivationRepository extends JpaRepository<RestaurantDeactivation, Long>
{
    Optional<RestaurantDeactivation> findFirstByRestaurantIdOrderByIdDesc(Long restaurantId);
}
