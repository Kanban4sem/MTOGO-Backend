package mtogo.feature.restaurant.data;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import mtogo.feature.restaurant.domain.Restaurant;
import mtogo.feature.restaurant.domain.RestaurantActivation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long>
{
    List<Restaurant> findByActivationAndIsAcceptingOrdersTrueOrderByIdAsc(RestaurantActivation activation);

    boolean existsByIdAndActivationAndIsAcceptingOrdersTrue(Long id, RestaurantActivation activation);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Restaurant r where r.id = :id")
    Optional<Restaurant> findByIdForUpdate(@Param("id") Long id);

    List<Restaurant> findAllByName(String name);

    boolean existsByNameIn(Collection<String> names);
}
