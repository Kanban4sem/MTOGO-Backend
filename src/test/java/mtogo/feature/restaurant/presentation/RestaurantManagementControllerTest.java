package mtogo.feature.restaurant.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import java.util.Map;
import io.restassured.specification.RequestSpecification;
import mtogo.feature.order.OrderTestData;
import mtogo.security.JwtService;
import mtogo.testsupport.AuthenticatedEndpointTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AuthenticatedEndpointTest
class RestaurantManagementControllerTest extends OrderTestData
{
    private static final String PROFILE = "/v1/restaurant/profile";
    private static final String ORDER_ACCEPTANCE = "/v1/restaurant/order-acceptance";
    private static final String ACTIVATION = "/v1/restaurant/activation";

    @LocalServerPort
    int port;
    @Autowired
    JwtService tokens;

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/restaurant/restaurant-management-controller/manage-access.csv", numLinesToSkip = 1)
    @DisplayName("Manage restaurant - every operation requires a restaurant manager")
    void manageAccess(String role, int expected, String reason)
    {
        long restaurantId = restaurant("Original", true);
        RequestSpecification request = switch (role)
        {
            case "ANONYMOUS" -> given().port(port);
            case "RESTAURANT" -> request(restaurantManager("manager@example.test", restaurantId));
            default -> request(user("requester@example.test", role));
        };

        request.get(PROFILE).then().statusCode(expected);
        put(request, PROFILE, Map.of("name", "Renamed"), expected);
        put(request, ORDER_ACCEPTANCE, Map.of("acceptsOrders", false), expected);
        put(request, ACTIVATION, Map.of("active", false), expected);
    }

    @Test
    @DisplayName("Update profile - scopes edits to the signed-in manager's restaurant")
    void profileBelongsToManager()
    {
        long own = restaurant("Own", true);
        long other = restaurant("Other", true);
        RequestSpecification owner = request(restaurantManager("owner@example.test", own));
        RequestSpecification otherOwner = request(restaurantManager("other@example.test", other));

        owner.get(PROFILE).then().statusCode(200).body("id", is((int) own)).body("name", is("Own"))
                .body("acceptsOrders", is(true)).body("activation", is("ACTIVE"));
        owner.contentType("application/json").body(Map.of("name", "  Renamed  ")).put(PROFILE).then().statusCode(200)
                .body("id", is((int) own)).body("name", is("Renamed"));
        owner.get(PROFILE).then().statusCode(200).body("name", is("Renamed"));
        put(owner, ORDER_ACCEPTANCE, Map.of("acceptsOrders", false), 200);
        put(owner, ACTIVATION, Map.of("active", false), 200);
        otherOwner.get(PROFILE).then().statusCode(200).body("id", is((int) other)).body("name", is("Other"))
                .body("acceptsOrders", is(true)).body("activation", is("ACTIVE"));
    }

    @Test
    @DisplayName("Get profile - reports a missing restaurant assignment")
    void reportsMissingRestaurantAssignment()
    {
        request(user("unassigned@example.test", "RESTAURANT")).get(PROFILE).then().statusCode(404)
                .contentType("application/problem+json").body("status", is(404));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/restaurant/restaurant-management-controller/update-profile-name.csv", numLinesToSkip = 1)
    @DisplayName("Update profile - requires a name from 1 to 100 characters")
    void updateProfileName(String input, int length, int expected, String reason)
    {
        long restaurantId = restaurant("Original", true);
        RequestSpecification manager = request(restaurantManager("manager@example.test", restaurantId));
        Map<String, String> body = switch (input)
        {
            case "missing" -> Map.of();
            case "blank" -> Map.of("name", " ".repeat(length));
            default -> Map.of("name", "a".repeat(length));
        };

        put(manager, PROFILE, body, expected);
        manager.get(PROFILE).then().statusCode(200).body("name", is(expected == 200 ? body.get("name") : "Original"));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/restaurant/restaurant-management-controller/update-settings-fields.csv", numLinesToSkip = 1)
    @DisplayName("Update settings - requires the boolean for the selected setting")
    void updateSettingsFields(String resource, String field, int expected, String reason)
    {
        long restaurantId = restaurant("Original", true);
        String body = field.equals("missing") ? "{}" : "{\"" + field + "\":null}";
        request(restaurantManager("manager@example.test", restaurantId)).contentType("application/json").body(body)
                .put("/v1/restaurant/" + resource).then().statusCode(expected).contentType("application/problem+json")
                .body("status", is(expected));
    }

    @Test
    @DisplayName("Update settings - makes the restaurant disappear and return without changing its menu")
    void settingsControlPublicVisibility()
    {
        long id = restaurant("Managed", true);
        item(menu(id, "Lunch", true), "Meal", true);
        RequestSpecification manager = request(restaurantManager("manager@example.test", id));

        assertPublicVisibility(id, true);
        put(manager, ORDER_ACCEPTANCE, Map.of("acceptsOrders", false), 200);
        assertPublicVisibility(id, false);
        put(manager, ORDER_ACCEPTANCE, Map.of("acceptsOrders", true), 200);
        assertPublicVisibility(id, true);

        put(manager, ACTIVATION, Map.of("active", false), 200);
        assertPublicVisibility(id, false);
        manager.get(PROFILE).then().statusCode(200).body("acceptsOrders", is(true)).body("activation",
                is("DEACTIVATED_BY_RESTAURANT"));
        put(manager, ACTIVATION, Map.of("active", true), 200);
        assertPublicVisibility(id, true);
    }

    @Test
    @DisplayName("Update activation - reports a conflict when an admin deactivated the restaurant")
    void cannotReverseAdminDeactivation()
    {
        long id = restaurant("Managed", true);
        jdbc.update("UPDATE restaurants SET activation = 'DEACTIVATED_BY_ADMIN' WHERE id = ?", id);
        RequestSpecification manager = request(restaurantManager("manager@example.test", id));

        manager.contentType("application/json").body(Map.of("active", true)).put(ACTIVATION).then().statusCode(409)
                .contentType("application/problem+json").body("status", is(409));
        manager.get(PROFILE).then().statusCode(200).body("activation", is("DEACTIVATED_BY_ADMIN"));
        assertPublicVisibility(id, false);
    }

    private void assertPublicVisibility(long id, boolean isVisible)
    {
        given().port(port).get("/v1/restaurants").then().statusCode(200).body("id",
                isVisible ? contains((int) id) : empty());
        var response = given().port(port).get("/v1/restaurants/{id}/menus", id).then()
                .statusCode(isVisible ? 200 : 404);
        if (isVisible)
        {
            response.body("[0].items[0].name", is("Meal"));
        }
    }

    private RequestSpecification request(long userId)
    {
        return given().port(port).auth().oauth2(tokens.issue(userId, 0, primaryRole(userId)).value());
    }

    private static void put(RequestSpecification request, String path, Map<String, ?> body, int expected)
    {
        request.contentType("application/json").body(body).put(path).then().statusCode(expected);
    }
}
