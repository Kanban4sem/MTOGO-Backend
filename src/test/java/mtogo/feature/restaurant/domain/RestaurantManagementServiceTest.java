package mtogo.feature.restaurant.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import mtogo.exceptions.ConflictException;
import mtogo.feature.order.OrderTestData;
import mtogo.feature.restaurant.presentation.dto.request.UpdateRestaurantActivationDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class RestaurantManagementServiceTest extends OrderTestData
{
    @Autowired
    RestaurantManagementService restaurants;

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/restaurant/restaurant-management-service/update-activation-transition.csv", numLinesToSkip = 1)
    @DisplayName("Update activation - a manager can reverse only a restaurant's self-deactivation")
    void updateActivationTransition(RestaurantActivation before, boolean isActive, RestaurantActivation after,
            String expected, String reason)
    {
        long restaurantId = restaurant("Managed", true);
        jdbc.update("UPDATE restaurants SET activation = ? WHERE id = ?", before.name(), restaurantId);
        long userId = restaurantManager("manager@example.test", restaurantId);
        var request = new UpdateRestaurantActivationDTO(isActive);

        if (expected.equals("ACCEPT"))
        {
            assertEquals(after, restaurants.updateActivation(userId, request).activation());
        } else
        {
            assertThrows(ConflictException.class, () -> restaurants.updateActivation(userId, request));
        }
        assertEquals(after, restaurants.getProfile(userId).activation());
    }
}
