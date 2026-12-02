package mtogo.feature.restaurant.data;

import java.util.List;
import java.util.Optional;
import mtogo.feature.restaurant.domain.Menu;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MenuRepository extends JpaRepository<Menu, Long>
{
    List<Menu> findByRestaurantIdAndIsActiveTrueOrderByIdAsc(Long restaurantId);

    List<Menu> findByRestaurantIdOrderByIdAsc(Long restaurantId);

    Optional<Menu> findByIdAndRestaurantId(Long id, Long restaurantId);
}
