package mtogo.feature.restaurant.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "restaurants")
@Getter
@Setter
@NoArgsConstructor
public class Restaurant
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(name = "accepts_orders", nullable = false)
    private boolean isAcceptingOrders;
    @Setter(AccessLevel.PACKAGE)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RestaurantActivation activation = RestaurantActivation.ACTIVE;

    public boolean canAcceptOrders()
    {
        return isAcceptingOrders && activation == RestaurantActivation.ACTIVE;
    }
}
