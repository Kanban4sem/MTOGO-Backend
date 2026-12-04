package mtogo.feature.restaurant.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "restaurant_deactivations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RestaurantDeactivation
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long restaurantId;
    @Column(nullable = false)
    private Long adminId;
    @Column(nullable = false)
    private Instant deactivatedAt;
    @ElementCollection
    @CollectionTable(name = "restaurant_deactivation_reasons", joinColumns = @JoinColumn(name = "deactivation_id"))
    @OrderColumn(name = "reason_index", nullable = false)
    @Column(name = "reason", nullable = false, length = 1000)
    private List<String> reasons = new ArrayList<>();

    RestaurantDeactivation(Long restaurantId, Long adminId, Instant deactivatedAt, List<String> reasons)
    {
        this.restaurantId = restaurantId;
        this.adminId = adminId;
        this.deactivatedAt = deactivatedAt;
        this.reasons.addAll(reasons);
    }
}
